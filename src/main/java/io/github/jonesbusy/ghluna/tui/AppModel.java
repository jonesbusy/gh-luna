package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentSubject;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.agent.ResumedAgent;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.BranchDeletion;
import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.FileChange;
import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.git.GitRemote;
import io.github.jonesbusy.ghluna.git.GitSetting;
import io.github.jonesbusy.ghluna.git.GitStash;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.git.GrepMatch;
import io.github.jonesbusy.ghluna.git.Kept;
import io.github.jonesbusy.ghluna.git.MergeConflicts;
import io.github.jonesbusy.ghluna.git.PullCheckout;
import io.github.jonesbusy.ghluna.git.TagDeletion;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.ActivityClient;
import io.github.jonesbusy.ghluna.github.AsyncMerge;
import io.github.jonesbusy.ghluna.github.AuthorCount;
import io.github.jonesbusy.ghluna.github.Blame;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.BranchPull;
import io.github.jonesbusy.ghluna.github.BranchSource;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.CodeMatches;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitChecks;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.CommitComment;
import io.github.jonesbusy.ghluna.github.Comparison;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.CopilotTarget;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.Diagnosis;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.DismissReason;
import io.github.jonesbusy.ghluna.github.Family;
import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FeedSource;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.FoundRepos;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.IssueClient;
import io.github.jonesbusy.ghluna.github.IssueDraft;
import io.github.jonesbusy.ghluna.github.IssueTemplate;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.LabelClient;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.LinkedBranch;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.Notification;
import io.github.jonesbusy.ghluna.github.NumberedAlert;
import io.github.jonesbusy.ghluna.github.OpenPulls;
import io.github.jonesbusy.ghluna.github.ProfileClient.PackageEntry;
import io.github.jonesbusy.ghluna.github.ProfileClient.PackageOwner;
import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullDraft;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.RepoForks;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.RepoSettings;
import io.github.jonesbusy.ghluna.github.Review;
import io.github.jonesbusy.ghluna.github.ReviewEvent;
import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.github.Reviewers;
import io.github.jonesbusy.ghluna.github.RunApproval;
import io.github.jonesbusy.ghluna.github.RunArtifact;
import io.github.jonesbusy.ghluna.github.RunJob;
import io.github.jonesbusy.ghluna.github.SavedReply;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.github.Stack;
import io.github.jonesbusy.ghluna.github.StackClient;
import io.github.jonesbusy.ghluna.github.StackPlace;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.github.TimelineEvent;
import io.github.jonesbusy.ghluna.github.ViewedFiles;
import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.github.Workflow;
import io.github.jonesbusy.ghluna.github.WorkflowDispatch;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.Readmes;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import io.github.jonesbusy.ghluna.tui.PickerState.Context;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * State transitions of the screen. Pure: no I/O, no threads. Side effects are returned as {@link Effect}s for the app
 * loop to run, and results come back through the {@code on...} methods.
 */
public final class AppModel {

    static final String WAIT = "Wait for the running operation to finish";

    /** Rows moved by Page Up and Page Down when the caller does not say how many fit on screen. */
    public static final int DEFAULT_PAGE_ROWS = 10;

    private int width = 80;
    private int height = 24;

    /** Far beyond any list, so Home and End are a move that clamps to the first or last row. */
    static final int FAR = 1 << 30;

    /**
     * What gh-luna starts with.
     *
     * @param root the folder scanned for clones
     * @param cloneRoot where a new clone goes: {@code root}, or the folder that holds the clone {@code root} is in
     * @param worktrees where a new worktree goes
     */
    public record Startup(
            Path root,
            Optional<LocalClone> enclosing,
            Optional<RepoRef> requested,
            boolean forcePicker,
            Path cloneRoot,
            WorktreeFolders worktrees) {

        /** For a sample screen or a test: everything goes under {@code root}. */
        public Startup(Path root, Optional<LocalClone> enclosing, Optional<RepoRef> requested, boolean forcePicker) {
            this(root, enclosing, requested, forcePicker, root, new WorktreeFolders(root.resolve("worktrees")));
        }
    }

    /** What the app loop must do after a transition. */
    public sealed interface Effect {
        record LoadPackages(long requestId, PackageOwner owner) implements Effect {}

        record LoadVersions(long requestId, PackageOwner owner, PackageEntry entry) implements Effect {}

        record LoadProfile(long requestId, String login, boolean contributions) implements Effect {}

        Effect NONE = new Nothing();
        Effect QUIT = new Quit();

        /** The effects run together, the ones that do nothing left out. */
        static Effect all(Effect... effects) {
            return all(List.of(effects));
        }

        static Effect all(List<Effect> effects) {
            List<Effect> kept = effects.stream()
                    .filter(effect -> !(effect instanceof Nothing))
                    .toList();
            return switch (kept.size()) {
                case 0 -> NONE;
                case 1 -> kept.getFirst();
                default -> new Batch(kept);
            };
        }

        record Nothing() implements Effect {}

        record Quit() implements Effect {}

        /**
         * Scan {@code root} for clones, list the owners, then list {@code scope}. Report each result back with the
         * same request id.
         */
        record Load(long requestId, Path root, RepoScope scope) implements Effect {}

        /**
         * GitHub's repository search for the filter of the repository list, {@code terms} as {@link PickerSearch#terms}
         * makes them, reported through {@link #onRepoSearch} or {@link #onRepoSearchFailed}. Read-only.
         */
        record SearchRepos(long requestId, String terms) implements Effect {}

        /**
         * The clone at {@code path} alone, without a fetch: after a change git made in it, GitHub has nothing new to say.
         * Reported as the clone's part of {@link LoadRepo} is. Read-only.
         */
        record LoadClone(long requestId, Path path) implements Effect {}

        /** {@code root} is the scanned folder: a clone of {@code repo} found there is used when {@code path} is empty. */
        record LoadRepo(long requestId, RepoRef repo, Optional<Path> path, Path root) implements Effect {}

        /**
         * The pull requests and issues of a repository, reported through {@link #onPulls} and {@link #onIssues}. With
         * {@code closedPulls}, the pull requests include closed and merged ones, and with {@code closedIssues}, the issues
         * include closed ones. With {@code fresh}, after a change, the copy saved before it is not shown again. {@code
         * pullPages} and {@code issuePages} are how many pages of each list to read: as many as the list already holds,
         * so a refresh does not drop the items read by scrolling, or 0 for a list the change behind this read left alone.
         */
        record LoadWork(
                long requestId,
                RepoRef repo,
                boolean closedPulls,
                boolean closedIssues,
                boolean fresh,
                int pullPages,
                int issuePages)
                implements Effect {}

        /**
         * The pages of a list after the {@code after} first, for a list scrolled near its end, reported through {@link
         * #onMoreWork}. {@code listsId} is the read of the lists they continue. Read-only.
         */
        record LoadMoreWork(long requestId, long listsId, RepoRef repo, boolean pullRequests, boolean closed, int after)
                implements Effect {}

        /**
         * GitHub's search for the keyword of the pull requests or issues tab, {@code terms} as {@link RepoSearch#terms}
         * makes them: {@code count} pages from page {@code from}, reported through {@link #onSearchWork}. From the first
         * page it is a new search, which replaces what was found; from a later one, the pages after what was found.
         * Read-only.
         */
        record SearchWork(long requestId, RepoRef repo, boolean pullRequests, String terms, int from, int count)
                implements Effect {}

        /**
         * The dashboard searches, reported through {@link #onDashboard}. {@code refresh} asks GitHub even when the
         * saved searches are recent: set by {@code r}.
         */
        record LoadDashboard(long requestId, Optional<String> owner, boolean refresh) implements Effect {}

        /**
         * Parts of one pull request, each read on its own and reported as it arrives: {@link #onPullHead}, {@link
         * #onPullReviews}, {@link #onPullComments}, {@link #onPullChecks}, or {@link #onPullFailure}. The checks follow the
         * head when both are asked for; alone, they read {@code headSha}. The parts are read after {@code delay}.
         */
        record LoadPull(
                long requestId,
                RepoRef repo,
                int number,
                Set<PullScreen.Part> parts,
                Optional<String> headSha,
                Optional<String> base,
                Duration delay)
                implements Effect {

            public LoadPull {
                parts = Set.copyOf(parts);
            }

            public LoadPull(
                    long requestId,
                    RepoRef repo,
                    int number,
                    Set<PullScreen.Part> parts,
                    Optional<String> headSha,
                    Optional<String> base) {
                this(requestId, repo, number, parts, headSha, base, Duration.ZERO);
            }

            /** The same read, at once. */
            public LoadPull now() {
                return new LoadPull(requestId, repo, number, parts, headSha, base);
            }
        }

        /**
         * Runs a confirmed change on a pull request, reported through {@link #onPullActionDone}. {@code change} holds
         * the new title or the labels for a rename or a label change.
         */
        record RunPull(
                long requestId,
                PullOperation operation,
                RepoRef repo,
                int number,
                String headSha,
                Optional<PullChange> change)
                implements Effect {}

        /** Checks a pull request out in the clone, once confirmed, reported through {@link #onPullActionDone}. */
        record CheckOutPull(long requestId, Path path, PullCheckout checkout) implements Effect {}

        /**
         * Parts of one issue, each read on its own and reported as it arrives: {@link #onIssueHead}, {@link
         * #onIssueComments}, or {@link #onIssueFailure}.
         */
        record LoadIssue(long requestId, RepoRef repo, int number, Set<IssueScreen.Part> parts) implements Effect {

            public LoadIssue {
                parts = Set.copyOf(parts);
            }
        }

        record LoadTransferTargets(long requestId, RepoRef repo, int number) implements Effect {}

        /** Where a branch for the issue can go, reported through {@link #onBranchSource}. Read-only. */
        record LoadBranchSource(long requestId, RepoRef repo, int number) implements Effect {}

        /**
         * Creates the confirmed branch on GitHub, then switches the clone at {@code checkout} to it, fetched from {@code
         * remote}. Without a clone to switch, {@code stays} says why. Reported through {@link #onIssueActionDone}.
         */
        record LinkBranch(
                long requestId,
                int number,
                PullChange.LinkBranch change,
                Optional<Path> checkout,
                Optional<String> remote,
                Optional<String> stays)
                implements Effect {}

        /** Switches the clone to a branch linked to an issue, reported through {@link #onIssueActionDone}. */
        record SwitchBranch(long requestId, Path path, PullCheckout checkout) implements Effect {}

        /**
         * Runs a confirmed change on an issue, reported through {@link #onIssueActionDone}. {@code change} holds the
         * new title or the labels for a rename or a label change.
         */
        record RunIssue(long requestId, PullOperation operation, RepoRef repo, int number, Optional<PullChange> change)
                implements Effect {}

        /** The repository's labels for the label picker, reported through {@link #onLabels}. Read-only. */
        record LoadLabels(long requestId, RepoRef repo) implements Effect {}

        /** The labels every one of {@code repos} has, reported as {@link LoadLabels} is. Read-only. */
        record LoadCommonLabels(long requestId, List<RepoRef> repos) implements Effect {

            public LoadCommonLabels {
                repos = List.copyOf(repos);
            }
        }

        /** The stacks of the repository, for the stacks popup: {@link #onStacks}. Read-only. */
        record LoadStacks(long requestId, RepoRef repo) implements Effect {}

        /** The stack numbered {@code stack}, for the pull request on screen: {@link #onStack}. Read-only. */
        record LoadStack(long requestId, RepoRef repo, int stack) implements Effect {}

        /**
         * Merges a stacked pull request with GitHub's asynchronous merge API, the pull requests below it along, at the
         * head the user saw: {@link #onStackMerge}. A write, confirmed in the stack merge popup.
         */
        record MergeStack(long requestId, RepoRef repo, int number, String headSha, MergeMethod method)
                implements Effect {}

        /** Asks again, after {@code delay}, where the asynchronous merge {@code uuid} stands: {@link #onStackMerge}. */
        record PollStackMerge(long requestId, RepoRef repo, int number, String uuid, Duration delay)
                implements Effect {}

        /** How many issues and pull requests carry a label, before its deletion: {@link #onLabelUses}. Read-only. */
        record CountLabelUses(long requestId, RepoRef repo, String name) implements Effect {}

        /**
         * Creates the label in the repository, confirmed in the label picker: {@link #onLabelCreated} or
         * {@link #onLabelRefused}.
         */
        record CreateLabel(long requestId, RepoRef repo, String name) implements Effect {}

        /**
         * Deletes the label from the repository, and so from every item, confirmed in the label picker:
         * {@link #onLabelDeleted} or {@link #onLabelRefused}.
         */
        record DeleteLabel(long requestId, RepoRef repo, String name) implements Effect {}

        /**
         * The users the repository lets be assigned, for the assignee picker, reported through {@link #onAssignees}.
         * Read-only.
         */
        record LoadAssignees(long requestId, RepoRef repo) implements Effect {}

        /**
         * The users and teams a review can be asked of, for the reviewer picker, reported through {@link #onReviewers}
         * with the pull request's {@code author}, whom the picker leaves out.
         */
        record LoadReviewers(long requestId, RepoRef repo, String author) implements Effect {}

        record LookupLogin(long requestId, String name, boolean exact) implements Effect {}

        /**
         * The repository's most recently updated issues and pull requests, for the references offered while a comment
         * or a description is written, reported through {@link #onReferences}. Read-only.
         */
        record LoadReferences(long requestId, RepoRef repo) implements Effect {}

        /** The signed-in user's saved replies, reported through {@link #onSavedReplies}. Read-only. */
        record LoadSavedReplies(long requestId) implements Effect {}

        /**
         * Looks up what follows {@code #} past the first read, after {@code delay}: the item numbered {@code query}, or
         * those whose title holds its words. Sent only if {@link #startReferenceSearch} still wants it once the pause
         * ends, and reported through {@link #onReferenceSearch}. Read-only.
         */
        record SearchReferences(long requestId, RepoRef repo, String query, Duration delay) implements Effect {}

        /**
         * The reactions on the description of #{@code number}, or on the comment {@code commentNodeId}, reported
         * through {@link #onReactions}. Read-only.
         */
        record LoadReactions(long requestId, RepoRef repo, int number, Optional<String> commentNodeId)
                implements Effect {}

        /**
         * Whether #{@code number} is an issue or a pull request, which a short reference does not say, reported through
         * {@link #onReference}. Read-only.
         */
        record ResolveReference(long requestId, RepoRef repo, int number) implements Effect {}

        /**
         * What the references of a conversation are, issues or pull requests with their titles and states, reported
         * through {@link #onMentions}. Read-only.
         */
        record ResolveMentions(long requestId, List<ItemRef> references) implements Effect {
            public ResolveMentions {
                references = List.copyOf(references);
            }
        }

        /**
         * The changed files of a pull request, reported through {@link #onDiff}, and beside them its review threads,
         * answered with {@code threadsId}. Read-only.
         *
         * @param conflicting the pull request when GitHub says it conflicts: the files that do are then found and
         *     reported through {@link #onConflicts}
         */
        record LoadDiff(
                long requestId,
                RepoRef repo,
                int number,
                Optional<PullRequest> conflicting,
                long threadsId,
                long viewedId)
                implements Effect {}

        /** The review threads of a pull request, for one of its commits' diff or after a new comment. */
        record LoadReviewThreads(long requestId, RepoRef repo, int number) implements Effect {}

        /**
         * Posts a review comment at once, after Enter in its confirmation: on the lines of {@code at} in the diff at
         * {@code commitId}.
         */
        record CommentOnPullDiff(
                long requestId, RepoRef repo, int number, String commitId, PullClient.DiffLines at, String text)
                implements Effect {}

        /** The commits of a pull request, reported through {@link #onCommits}. Read-only. */
        record LoadCommits(long requestId, RepoRef repo, int number) implements Effect {}

        /** The changed files of one commit, reported through {@link #onDiff}. Read-only. */
        record LoadCommitDiff(long requestId, RepoRef repo, String sha) implements Effect {}

        /** The comments of a commit, read beside its diff and again after a new one. */
        record LoadCommitComments(long requestId, RepoRef repo, String sha) implements Effect {}

        /** The checks of one commit and the pull requests that contain it, answered by {@link #onCommitChecks}. */
        record LoadCommitChecks(long requestId, RepoRef repo, String sha) implements Effect {}

        /** Replaces the text of the user's own comment on a commit, after Enter in its confirmation. */
        record EditCommitComment(long requestId, RepoRef repo, long commentId, String text) implements Effect {}

        /** Deletes one comment on a commit, after Enter in its confirmation. */
        record DeleteCommitComment(long requestId, RepoRef repo, long commentId) implements Effect {}

        /** Replaces the text of the user's own review comment, after Enter in its confirmation. */
        record EditReviewComment(long requestId, RepoRef repo, long commentId, String text) implements Effect {}

        /** Deletes one review comment, after Enter in its confirmation. */
        record DeleteReviewComment(long requestId, RepoRef repo, long commentId) implements Effect {}

        /** Replies in a review thread, after Enter in its confirmation: {@code commentId} is its first comment. */
        record ReplyToReview(long requestId, RepoRef repo, int number, long commentId, String text) implements Effect {}

        /** Resolves a review thread, or unresolves it, after Enter in its confirmation. */
        record ResolveThread(long requestId, String threadId, boolean resolve) implements Effect {}

        /** Which files of a pull request the user marked as viewed, read beside its diff. Read-only. */
        record LoadViewedFiles(long requestId, RepoRef repo, int number) implements Effect {}

        /** Marks a file of a pull request as viewed, or unmarks it, after Enter in its confirmation. */
        record MarkFileViewed(long requestId, String pullId, String path, boolean viewed) implements Effect {}

        /**
         * Submits the user's review, after Enter in its confirmation: its summary, its event and its pending line
         * comments, in one call.
         */
        record SubmitReview(
                long requestId,
                RepoRef repo,
                int number,
                String commitId,
                ReviewEvent event,
                String text,
                List<PullClient.DraftComment> comments)
                implements Effect {}

        /**
         * Posts a comment on a commit, after Enter in its confirmation: on the line at {@code place}, or on the whole
         * commit.
         */
        record CommentOnCommit(
                long requestId, RepoRef repo, String sha, String text, Optional<CommitComment.Place> place)
                implements Effect {}

        /** Page {@code page} (from 1) of the commits of {@code branch}, reported through {@link #onHistory}. Read-only. */
        record LoadHistory(long requestId, RepoRef repo, String branch, int page) implements Effect {}

        /**
         * The page of GitHub's tags after the cursor {@code after}, for the history, reported through {@link
         * #onHistoryTags}. Read-only.
         */
        record LoadHistoryTags(long requestId, RepoRef repo, Optional<String> after) implements Effect {}

        /**
         * Page {@code page} (from 1) of the commits whose message holds {@code text}: git's when {@code checkout} is
         * given, of {@code only} or of every ref, otherwise GitHub's search. Reported through {@link #onCommitsFound}
         * or {@link #onCommitSearchFailure}. Read-only.
         */
        record SearchCommits(
                long requestId, RepoRef repo, Optional<Path> checkout, Optional<GitLog.Ref> only, String text, int page)
                implements Effect {}

        /**
         * The commits of the {@code tags} a search found, from the clone in {@code checkout} by name, otherwise from
         * GitHub by {@code shas}. Reported as {@link SearchCommits} is. Read-only.
         */
        record LoadTaggedCommits(
                long requestId, RepoRef repo, Optional<Path> checkout, List<GitLog.Ref> tags, List<String> shas)
                implements Effect {}

        /**
         * The branches of the repository on GitHub, counted against {@code defaultBranch}, reported through
         * {@link #onGitHubBranches}. Read-only.
         */
        record LoadGitHubBranches(long requestId, RepoRef repo, String defaultBranch) implements Effect {}

        /** {@code base...head} on GitHub, reported through {@link #onComparison}. Read-only. */
        record LoadCompare(long requestId, RepoRef repo, String base, String head) implements Effect {}

        /**
         * Page {@code page} (from 1, oldest first) of the commits of {@code baseSha...headSha}, reported through
         * {@link #onCompareCommits}. Read-only.
         */
        record LoadCompareCommits(long requestId, RepoRef repo, String baseSha, String headSha, int page)
                implements Effect {}

        /**
         * Where the checks of each commit in {@code shas} stand, for a list of commits just read, reported through
         * {@link #onCheckRollups}; a failed read is not reported. Read-only.
         */
        record LoadCheckRollups(long requestId, RepoRef repo, List<String> shas) implements Effect {

            public LoadCheckRollups {
                shas = List.copyOf(shas);
            }
        }

        /**
         * The tags of the repository: the clone's, with whether its remote has each, when {@code checkout} is given,
         * otherwise GitHub's. Reported through {@link #onLocalTags} or {@link #onGitHubTags}. Read-only.
         */
        record LoadTags(long requestId, RepoRef repo, Optional<Path> checkout) implements Effect {}

        /**
         * Creates the tag the user confirmed in the clone, on {@code commit} or the checked-out commit, annotated with
         * {@code message} when there is one. Reported through {@link #onTagCreated} or {@link #onTagRefused}.
         */
        record CreateTag(long requestId, Path checkout, String name, Optional<String> commit, Optional<String> message)
                implements Effect {}

        /**
         * Asks GitHub whether {@code repo} has a tag named {@code name}, and when it has none, which commit a new tag
         * goes on: {@code target}, or the head of {@code branch}. Reported through {@link #onGitHubTagFree},
         * {@link #onGitHubTagTaken} or {@link #onTagRefused}. Read-only.
         */
        record CheckGitHubTag(long requestId, RepoRef repo, String name, Optional<Commit> target, String branch)
                implements Effect {}

        /**
         * Creates the tag the user confirmed on GitHub, on {@code sha}, annotated with {@code message} when there is
         * one. Reported through {@link #onTagCreated} or {@link #onTagRefused}.
         */
        record CreateGitHubTag(long requestId, RepoRef repo, String name, String sha, Optional<String> message)
                implements Effect {}

        /**
         * Pushes the tag the user confirmed to {@code remote}, and nothing else. Reported through {@link #onTagPushed}
         * or {@link #onTagPushRefused}.
         */
        record PushTag(long requestId, Path checkout, String remote, String name) implements Effect {}

        /**
         * Which of the tags {@code names} a release on GitHub uses, before a deletion on the remote is proposed.
         * Reported through {@link #onTagReleases} or {@link #onTagReleasesUnknown}. Read-only.
         */
        record FindTagReleases(long requestId, RepoRef repo, List<String> names) implements Effect {

            public FindTagReleases {
                names = List.copyOf(names);
            }
        }

        /**
         * Deletes the tags the user confirmed, each on the remote first, then in the clone. Reported through {@link
         * #onTagsDeleted} or {@link #onTagDeletionRefused}.
         */
        record DeleteTags(long requestId, Path checkout, List<TagDeletion> deletions) implements Effect {

            public DeleteTags {
                deletions = List.copyOf(deletions);
            }
        }

        /**
         * The latest workflow runs, of every workflow or of {@code workflowId}, reported through {@link #onRuns}.
         * Read-only.
         */
        record LoadRuns(long requestId, RepoRef repo, Optional<Long> workflowId, Duration delay) implements Effect {

            public LoadRuns(long requestId, RepoRef repo, Optional<Long> workflowId) {
                this(requestId, repo, workflowId, Duration.ZERO);
            }
        }

        /**
         * What a workflow asks for when run by hand, read from its file, reported through {@link #onDispatchForm}.
         * Read-only.
         */
        record LoadDispatch(long requestId, RepoRef repo, long workflowId) implements Effect {}

        /**
         * Runs a workflow by hand, after the user confirmed it. Reported through {@link #onDispatched} or {@link
         * #onDispatchRefused}.
         */
        record Dispatch(long requestId, RepoRef repo, long workflowId, String ref, Map<String, String> inputs)
                implements Effect {

            public Dispatch {
                inputs = Map.copyOf(inputs);
            }
        }

        /**
         * What the approval of a held run names: its pull request and the files it changes under {@code .github/}.
         * Reported through {@link #onRunApproval} or {@link #onRunApprovalFailure}. Read-only.
         */
        record LoadRunApproval(long requestId, RepoRef repo, WorkflowRun run) implements Effect {}

        /**
         * Approves the held run the user confirmed on the actions tab. Reported through {@link #onRunsApproved} or
         * {@link #onRunsApproveRefused}.
         */
        record ApproveRuns(long requestId, RepoRef repo, RunApproval approval) implements Effect {}

        /**
         * Runs a finished job again, once the user confirmed it in the run popup. Reported through {@link #onRerun} or
         * {@link #onRerunRefused}.
         */
        record RerunJob(long requestId, RepoRef repo, long jobId, String name) implements Effect {}

        /**
         * Runs a finished run again, its failed jobs only or every job, once the user confirmed it. Reported through
         * {@link #onRerun} or {@link #onRerunRefused}.
         *
         * @param what the jobs in words, for the notice once GitHub has started them
         */
        record RerunRun(long requestId, RepoRef repo, long runId, boolean failedOnly, String what) implements Effect {}

        /**
         * Cancels a queued or running run, once the user confirmed it on the actions tab or in the run popup. Reported
         * through {@link #onRunCancelled} or {@link #onRunCancelRefused}.
         */
        record CancelRun(long requestId, RepoRef repo, WorkflowRun run) implements Effect {}

        /**
         * The commits of the last year on the default branch, reported through {@link #onYearCommits} or {@link
         * #onYearCommitsFailure}. It can wait for GitHub to count them: it stops once {@link #wantsCount} says no.
         * Read-only.
         */
        record LoadYearCommits(long requestId, RepoRef repo) implements Effect {}

        /**
         * The whole history of the default branch by week and by person, reported through {@link #onCommitActivity} or
         * {@link #onCommitActivityFailure}. It can wait for GitHub to count, and stops once {@link #wantsCount} says no.
         * Read-only.
         */
        record LoadCommitActivity(long requestId, RepoRef repo) implements Effect {}

        /** How the user watches a repository, reported through {@link #onWatching}. Read-only. */
        record LoadWatch(long requestId, RepoRef repo) implements Effect {}

        /**
         * Watches a repository, stops watching it or ignores it, once the user confirmed it in the watch popup. Reported
         * through {@link #onWatched} or {@link #onWatchRefused}.
         */
        record Watch(long requestId, RepoRef repo, Subscription state) implements Effect {}

        /** The topics of a repository, for the topics popup: reported through {@link #onTopics}. Read-only. */
        record LoadTopics(long requestId, RepoRef repo) implements Effect {}

        /**
         * Adds a topic to a repository or removes one, once the user confirmed it in the topics popup. Reported through
         * {@link #onTopicChanged} or {@link #onTopicRefused}.
         */
        record ChangeTopic(long requestId, RepoRef repo, String topic, boolean add) implements Effect {}

        /** The settings of a repository, for the settings popup: reported through {@link #onSettings}. Read-only. */
        record LoadSettings(long requestId, RepoRef repo) implements Effect {}

        /**
         * Changes settings of a repository, once the user confirmed them in the settings popup. Reported through
         * {@link #onSettingsChanged} or {@link #onSettingsRefused}.
         */
        record ChangeSettings(long requestId, RepoRef repo, RepoSettings.Changes changes) implements Effect {}

        /** The workflows of a repository, reported through {@link #onWorkflows}. Read-only. */
        record LoadWorkflows(long requestId, RepoRef repo) implements Effect {}

        /**
         * The first page of the open security alerts of one kind of a repository, or of its advisories, reported through
         * {@link SecurityModel#onSecurityAlerts} or {@link SecurityModel#onSecurityAlertsFailure}. Read-only.
         */
        record LoadSecurityAlerts(long requestId, RepoRef repo, SecurityKind kind, boolean closed) implements Effect {

            /** The open alerts only. */
            public LoadSecurityAlerts(long requestId, RepoRef repo, SecurityKind kind) {
                this(requestId, repo, kind, false);
            }
        }

        /**
         * The pages of security alerts GitHub named {@code next}, after the ones the popup holds, reported through {@link
         * SecurityModel#onMoreSecurityAlerts} or {@link SecurityModel#onMoreSecurityAlertsFailure}. Read-only.
         */
        record LoadMoreSecurityAlerts(long requestId, SecurityKind kind, List<String> next) implements Effect {}

        /**
         * Whether each Dependabot alert of {@code numbers} has a fixing pull request, for the {@code has:fix} filter,
         * reported through {@link SecurityModel#onAlertFixes} or {@link SecurityModel#onAlertFixesFailure}. Read-only.
         */
        record LoadAlertFixes(long requestId, RepoRef repo, List<Integer> numbers) implements Effect {

            public LoadAlertFixes {
                numbers = List.copyOf(numbers);
            }
        }

        /**
         * The pull request that fixes a Dependabot alert, reported through {@link SecurityModel#onFixingPull} or {@link
         * SecurityModel#onFixingPullFailure}. Read-only.
         */
        record LoadFixingPull(long requestId, RepoRef repo, DependabotAlert alert) implements Effect {}

        /**
         * One security alert read alone by its {@link SecurityAlert#id}, which says more than the list, reported through
         * {@link SecurityModel#onSecurityAlert} or {@link SecurityModel#onSecurityAlertFailure}. Read-only.
         */
        record LoadSecurityAlert(long requestId, RepoRef repo, SecurityKind kind, String id) implements Effect {}

        /**
         * Reopens a dismissed or resolved alert, once the user confirmed it in the security popup. Reported through
         * {@link SecurityModel#onAlertReopened} or {@link SecurityModel#onAlertReopenFailure}.
         */
        record ReopenAlert(long requestId, RepoRef repo, NumberedAlert alert) implements Effect {}

        /**
         * Dismisses several marked alerts of one kind with the same reason and comment, once the user confirmed them
         * together, a few at a time. Each answer is reported through {@link SecurityModel#onAlertDismissStep}, then {@link
         * SecurityModel#onAlertsDismissed}.
         */
        record DismissAlerts(
                long requestId,
                RepoRef repo,
                List<NumberedAlert> alerts,
                DismissReason reason,
                Optional<String> comment)
                implements Effect {

            public DismissAlerts {
                alerts = List.copyOf(alerts);
            }
        }

        /**
         * Dismisses an open alert with a reason and an optional comment, once the user confirmed it in the security
         * popup. Reported through {@link SecurityModel#onAlertDismissed} or {@link SecurityModel#onAlertDismissFailure}.
         */
        record DismissAlert(
                long requestId, RepoRef repo, NumberedAlert alert, DismissReason reason, Optional<String> comment)
                implements Effect {}

        /** The jobs of a workflow run with their steps, reported through {@link #onJobs}. Read-only. */
        record LoadJobs(long requestId, RepoRef repo, long runId, Duration delay) implements Effect {

            public LoadJobs(long requestId, RepoRef repo, long runId) {
                this(requestId, repo, runId, Duration.ZERO);
            }
        }

        /** The artifacts of a workflow run, reported through {@link #onArtifacts}. Read-only. */
        record LoadArtifacts(long requestId, RepoRef repo, long runId, Duration delay) implements Effect {}

        /** One workflow run read again, reported through {@link #onRun}. Read-only. */
        record LoadRun(long requestId, RepoRef repo, long runId, Duration delay) implements Effect {

            public LoadRun(long requestId, RepoRef repo, long runId) {
                this(requestId, repo, runId, Duration.ZERO);
            }
        }

        /**
         * The log of a GitHub Actions job, reported through {@link #onJobLog}. Read-only.
         *
         * @param steps the steps of the job when they are known, read beside the log when empty
         */
        record LoadJobLog(long requestId, RepoRef repo, long jobId, List<RunJob.Step> steps) implements Effect {}

        /**
         * One job read again while its log is followed, reported through {@link #onJob} or {@link #onJobLogFailure}.
         * Read-only.
         */
        record ReadJob(long requestId, RepoRef repo, long jobId) implements Effect {}

        /** Waits {@code delay} before the next read of a followed job, then reports through {@link #onJobDue}. */
        record WaitJob(long requestId, long jobId, Duration delay) implements Effect {}

        /**
         * What an author has open in a repository, asked after {@code delay} if {@link #wantsAuthorCount} still says so,
         * and reported through {@link #onAuthorCount}. Read-only.
         */
        record LoadAuthorCount(long requestId, RepoRef repo, String login, Duration delay) implements Effect {}

        /**
         * The latest releases of a repository, reported through {@link #onReleases} as their pages arrive. {@code pages}
         * is how many pages to read: as many as the tab already holds, so a refresh does not drop the releases read by
         * scrolling. Read-only.
         */
        record LoadReleases(long requestId, RepoRef repo, int pages) implements Effect {}

        /**
         * The pages of releases after the {@code after} first, for a tab scrolled near its end, reported through {@link
         * #onMoreReleases}. {@code listsId} is the read of the releases they continue, and {@code latest} the release
         * already known as the latest. Read-only.
         */
        record LoadMoreReleases(long requestId, long listsId, RepoRef repo, int after, OptionalLong latest)
                implements Effect {}

        /**
         * The first {@code pages} pages of a repository's discussions, reported through {@link
         * DiscussionModel#onDiscussions} as they arrive. Read-only.
         */
        record LoadDiscussions(long requestId, RepoRef repo, DiscussionClient.Scope scope, int pages)
                implements Effect {}

        /**
         * The page of discussions the cursor {@code after} names, reported through {@link
         * DiscussionModel#onMoreDiscussions}. Read-only.
         */
        record LoadMoreDiscussions(long requestId, RepoRef repo, DiscussionClient.Scope scope, String after)
                implements Effect {}

        /**
         * GitHub's search for discussions, {@code pages} pages of it from the one the cursor {@code after} names, reported
         * through {@link DiscussionModel#onFound}. Read-only.
         */
        record FindDiscussion(long requestId, RepoRef repo, String title) implements Effect {}

        record SearchDiscussions(long requestId, String terms, Optional<String> after, int pages) implements Effect {}

        /** A confirmed reaction, vote or subscription change. */
        record DiscussionDestinations(long requestId, RepoRef repo) implements Effect {}

        record DiscussionForm(long requestId, RepoRef repo, DiscussionClient.Category category) implements Effect {}

        record CreateDiscussion(long requestId, String repositoryId, String categoryId, String title, String body)
                implements Effect {}

        record DiscussionLabels(long requestId, RepoRef repo) implements Effect {}

        record RunDiscussion(long requestId, RepoRef repo, int number, DiscussionOperation operation)
                implements Effect {}

        /** One discussion with its comments, reported through {@link DiscussionModel#onDiscussion}. Read-only. */
        record LoadDiscussion(long requestId, RepoRef repo, int number) implements Effect {}

        /** The categories of the discussions, reported through {@link DiscussionModel#onCategories}. Read-only. */
        record LoadDiscussionCategories(long requestId, RepoRef repo) implements Effect {}

        /**
         * One release by its id, reported through {@link #onRelease}: the one a notification links, when the releases
         * listed do not hold it. It carries the id of the list's read, so a later read of the tab drops it.
         */
        record LoadRelease(long requestId, RepoRef repo, long id) implements Effect {}

        /**
         * Puts {@code text} on the clipboard, reported through {@link #onCopied}. {@code what} names it in the note:
         * "the link of v1.2.0".
         */
        record Copy(String text, String what) implements Effect {}

        /**
         * Reads the system's clipboard and pastes the text as an {@link Action.Paste}; a
         * clipboard that cannot be read is reported through {@link #onClipboardUnread}. Nothing leaves the machine.
         */
        record ReadClipboard() implements Effect {}

        /**
         * Reads the account, the token's scopes, the rate limits, the tools and the agents' quotas for the doctor popup.
         *
         * @param fresh whether the quotas are asked again even when they were a moment ago
         */
        record Diagnose(long requestId, boolean fresh) implements Effect {}

        record PrepareTask(long id, AgentTask task) implements Effect {}

        record LaunchTask(long id, AgentTask task, Optional<ModelChoice> model) implements Effect {}

        record CleanTask(long id, AgentTask task) implements Effect {}

        /**
         * Removes the worktree of a finished write task with its tab, after the user confirmed it: {@link
         * AgentModel#onTaskRemoved} or {@link AgentModel#onTaskKept}. The branch stays.
         *
         * @param discard whether the user confirmed, a second time, that uncommitted work is lost
         */
        record RemoveTask(long id, AgentTask task, Optional<Tab> tab, boolean discard) implements Effect {}

        /**
         * Looks for the terminal backend and the coding agents installed, then reads what {@code folder} holds for them:
         * {@link AgentModel#onAgentsFound}. Read-only.
         */
        record FindAgents(long requestId, Path folder) implements Effect {}

        /** The models {@code kind} offers, which no model is asked for: {@link AgentModel#onAgentModels}. Read-only. */
        record ListModels(long requestId, AgentKind kind, Path folder) implements Effect {}

        /**
         * What is left of the plan of each of {@code kinds}, one answer each: {@link AgentModel#onAgentQuota}. No model
         * is asked anything. Read-only.
         */
        record ReadQuotas(long requestId, List<AgentKind> kinds, Path folder) implements Effect {}

        /** The changed files of a pull request, for a question about it: {@link AgentModel#onAgentPullFiles}. Read-only. */
        record LoadAgentPull(long requestId, RepoRef repo, int number) implements Effect {}

        /**
         * A pull request with its description, for a question asked from its row: {@link AgentModel#onAgentPullHead} or
         * {@link AgentModel#onAgentPullFailure}. Read-only.
         */
        record LoadAgentPullHead(long requestId, RepoRef repo, int number) implements Effect {}

        /**
         * A review thread as it is now, for a question about it: {@link AgentModel#onAgentThread} or {@link
         * AgentModel#onAgentThreadFailure}. Read-only.
         */
        record LoadAgentThread(long requestId, String threadId) implements Effect {}

        /** Which forks of {@code repo} the user has: one of them may be cloned when {@code repo} is not. */
        record FindOwnForks(long requestId, RepoRef repo) implements Effect {}

        record CheckCopilot(long requestId, RepoRef repo, int number) implements Effect {}

        record AssignCopilot(long requestId, RepoRef repo, int number, CopilotTarget target, String instructions)
                implements Effect {}

        /**
         * An issue and its comments, for a question asked from its row: {@link AgentModel#onAgentIssueHead}, {@link
         * AgentModel#onAgentIssueComments} or {@link AgentModel#onAgentIssueFailure}. Read-only.
         */
        record LoadAgentIssue(long requestId, RepoRef repo, int number) implements Effect {}

        /**
         * Lets coding agents run in the folder as the user was shown it, {@code seen}, never as it is read again:
         * {@link AgentModel#onAgentFolderTrusted}. Writes only gh-luna's own list of trusted folders.
         */
        record TrustAgentFolder(long requestId, AgentTrust.Inspection seen) implements Effect {}

        /**
         * Lets git run in the folder, whose own configuration or hooks the user was shown, so that an agent can too:
         * {@link AgentModel#onAgentFolderTrusted}. Writes only gh-luna's own list of trusted folders.
         */
        record TrustGitFolder(long requestId, Path folder) implements Effect {}

        /**
         * Asks the agent, read-only, after the user confirmed it. Its events come back grouped, by {@code runId}:
         * {@link AgentModel#onAgentEvents}, or {@link AgentModel#onAgentNotStarted} when nothing ran.
         *
         * @param runId the {@link AgentQuestion#turn() turn}: a follow-up has its own, so an event of the question before
         *     it is never taken for one of its answer
         * @param session the conversation a follow-up continues
         */
        record AskAgent(
                long runId,
                AgentKind kind,
                Optional<ModelChoice> model,
                Path folder,
                Optional<String> session,
                String prompt)
                implements Effect {}

        /**
         * Opens the conversation of a run in the agent's own interface, in a tab of Herdr named {@code title}, after the
         * user confirmed it: {@link AgentModel#onAgentOpened}. The agent has its normal tools there.
         */
        record OpenAgent(long runId, AgentKind kind, Path folder, String session, String title) implements Effect {}

        /** Stops the question asked under {@code runId} and its child processes, even while it is still starting. */
        record StopAgent(long runId) implements Effect {}

        /**
         * A conversation in a tab of Herdr, read-only, where the user stays in gh-luna: its tab opens when none is open
         * for it (again on {@code session} once it was closed), {@code message} goes once its agent takes one, and
         * {@code focus} moves the focus there. Answered by {@link AgentModel#onTabOpened}, {@link AgentModel#onAgentRecorded} and the others.
         */
        record TabAgent(
                AgentSubject subject,
                long runId,
                AgentKind kind,
                Optional<ModelChoice> model,
                Path folder,
                Optional<String> session,
                Optional<Tab> tab,
                Optional<String> message,
                String title,
                boolean focus)
                implements Effect {}

        /** Stops the answer in a conversation's tab; the conversation and its tab stay. */
        record StopTab(long runId) implements Effect {}

        /** Closes a conversation's tab, the one gh-luna opened only, after Delete was confirmed: {@link AgentModel#onTabClosed}. */
        record CloseTab(
                long runId, AgentKind kind, Path folder, Optional<String> session, Optional<Tab> tab, String title)
                implements Effect {}

        /**
         * Looks for the terminal backend and the coding agents installed, for the agents screen to say why none can
         * start: {@link AgentModel#onAgentsChecked}. Read-only, and of folders only whether {@code worktrees}, those of the write
         * tasks without a tab by run id, are still there: {@link AgentModel#onWorktreeGone}. Copilot's work on GitHub is
         * read beside, with the reviews asked for in {@code repos}: {@link AgentModel#onCloudRuns}.
         */
        record CheckAgents(long requestId, Map<Long, Path> worktrees, List<RepoRef> repos) implements Effect {
            public CheckAgents {
                worktrees = Map.copyOf(worktrees);
                repos = List.copyOf(repos);
            }
        }

        record WaitCloud(long requestId, Duration delay) implements Effect {}

        /**
         * Looks after {@code delay} for the agents the user resumed in the worktrees of Write tasks:
         * {@link AgentModel#onResumed}. Read-only.
         */
        record ReadResumed(long requestId, Duration delay) implements Effect {}

        /** Moves the focus to an agent the user resumed: {@link AgentModel#onResumedFocused}. */
        record FocusResumed(long rowId, ResumedAgent.Pane pane) implements Effect {}

        record ReadCloud(long requestId, List<RepoRef> repos) implements Effect {}

        /** Stops the coding agent on the branch of a task, once confirmed: {@link AgentModel#onCloudStopped}. */
        record StopCloud(RepoRef repo, String branch) implements Effect {}

        /** Deletes Copilot's tasks on GitHub, once confirmed: {@link AgentModel#onCloudDeleted}. */
        record DeleteCloud(List<String> taskIds) implements Effect {
            public DeleteCloud {
                taskIds = List.copyOf(taskIds);
            }
        }

        /** Reads the sessions of one of Copilot's tasks: {@link AgentModel#onCloudSessions}. */
        record LoadCloudSessions(long requestId, String taskId) implements Effect {}

        /** Follows what a session writes, through GitHub CLI, until {@link AgentModel#followedLog} names another. */
        record FollowCloudLog(long requestId, RepoRef repo, String taskId, String sessionId, String login)
                implements Effect {}

        /** Remembers the sessions taken off the agents screen, on this machine only. */
        record SaveHiddenSessions(Map<String, Instant> hidden) implements Effect {
            public SaveHiddenSessions {
                hidden = Map.copyOf(hidden);
            }
        }

        /**
         * Runs a confirmed change on each item: the marked ones, or the one under the cursor. Reported through
         * {@link #onBulkDone}.
         */
        record RunBulk(long requestId, PullOperation operation, List<WorkItem> items, BulkLabels.Change names)
                implements Effect {

            public RunBulk {
                items = List.copyOf(items);
            }
        }

        /**
         * The signed-in user's inbox, reported through {@link #onInbox}, {@link #onInboxFailure} or {@link
         * #onInboxSignIn}. With {@code unreadOnly}, threads already read are left out. Read-only.
         */
        record LoadInbox(long requestId, boolean unreadOnly) implements Effect {}

        record GlobalQuery(long requestId, String terms, int page, int pages) implements Effect {}

        /**
         * The activity feed, reported through {@link #onFeed}, {@link #onFeedUnchanged}, {@link #onFeedFailure} or
         * {@link #onFeedSignIn}, then the titles its events lack through {@link #onFeedTitles}. Read-only.
         *
         * @param source whose activity to read
         */
        record LoadFeed(long requestId, FeedSource source) implements Effect {}

        /** Waits {@code delay} before the next read of the feed, then reports through {@link #onFeedDue}. */
        record WaitFeed(long waitId, Duration delay) implements Effect {}

        /**
         * Saves the feed's keyword in the configuration folder, read back at the next start. A failure is reported
         * through {@link #onFeedFilterUnsaved}; the keyword stays for this run.
         */
        record SaveFeedFilter(String keyword) implements Effect {}

        /** Runs a confirmed change on inbox threads, one by one, reported through {@link #onInboxDone}. */
        record RunInbox(long requestId, InboxOperation operation, List<Notification> threads) implements Effect {

            public RunInbox {
                threads = List.copyOf(threads);
            }
        }

        /** Asks GitHub where a fork comes from, reported through {@link #onUpstream}. Read-only. */
        record FindUpstream(long requestId, RepoRef fork) implements Effect {}

        /** Asks GitHub for the forks of a repository, reported through {@link #onForks}. Read-only. */
        record FindForks(long requestId, RepoRef repo, Optional<String> login) implements Effect {}

        /**
         * Lists the clone's stashes, remotes or worktrees for their popup, reported through {@link #onStashes}, {@link
         * #onRemotes} or {@link #onWorktrees}, or {@link #onCloneReadFailure}. Read-only.
         */
        record ReadClone(long requestId, Path checkout, CloneList list) implements Effect {}

        /** What the stash, remotes and worktrees popups list. */
        enum CloneList {
            STASHES,
            REMOTES,
            WORKTREES
        }

        /**
         * The commits of the clone from {@code only} back, or of every branch and tag, after the first {@code skip},
         * reported through {@link #onCloneGraph}. Read-only, without the network.
         */
        record LoadCloneGraph(long requestId, Path checkout, Optional<GitLog.Ref> only, int skip) implements Effect {}

        /**
         * The figures of the repository: the clone's when {@code checkout} is given, otherwise GitHub's on {@code
         * branch}. Reported through {@link #onStats} as they come. Read-only.
         */
        record LoadStats(long requestId, RepoRef repo, Optional<Path> checkout, Optional<String> branch)
                implements Effect {}

        /** The configuration git applies in the clone, reported through {@link #onGitSettings}. Read-only. */
        record LoadGitSettings(long requestId, Path checkout) implements Effect {}

        /** The diff of a stash, reported through {@link #onStashDiff}. Read-only. */
        record LoadStashDiff(long requestId, Path checkout, GitStash stash) implements Effect {}

        /**
         * A change to the clone the user confirmed in the stash, remotes or worktrees popup, reported through {@link
         * #onCloneChanged}.
         */
        record ChangeClone(long requestId, Path checkout, CloneChange change) implements Effect {}

        /** Lists the clone's branches for the branch picker, reported through {@link #onBranches}. Read-only. */
        record LoadBranches(long requestId, Path checkout) implements Effect {}

        /**
         * Reads the latest pull request from each of {@code branches} in {@code repos}, whose head one of {@code owners}
         * holds, for the branch picker: reported through {@link #onBranchPulls}. Read-only.
         */
        record LoadBranchPulls(long requestId, List<RepoRef> repos, List<String> branches, Set<String> owners)
                implements Effect {

            public LoadBranchPulls {
                repos = List.copyOf(repos);
                branches = List.copyOf(branches);
                owners = Set.copyOf(owners);
            }
        }

        /**
         * Counts, for each way to delete a branch, the commits no other branch or tag has. Reported through {@link
         * #onLostCommits}. Read-only.
         */
        record CountLostCommits(long requestId, Path checkout, List<List<BranchDeletion>> choices) implements Effect {

            public CountLostCommits {
                choices = choices.stream().map(List::copyOf).toList();
            }
        }

        record LoadHead(long requestId, Path checkout) implements Effect {}

        record CheckLease(long requestId, Path checkout, String branch, String remote) implements Effect {}

        record ForcePush(long requestId, Path checkout, Git.Lease lease) implements Effect {}

        record Discard(long requestId, Path checkout, RepoPopup.Discard plan) implements Effect {}

        /**
         * Commits {@code paths} of the clone, or every change when empty, after the user confirmed it. Reported through
         * {@link #onCommitted} or {@link #onCommitRefused}.
         */
        record CommitChanges(
                long requestId, Path checkout, String message, List<String> paths, Optional<Git.Head> amend)
                implements Effect {
            public CommitChanges {
                paths = List.copyOf(paths);
            }
        }

        /**
         * Reads what a new pull request starts from: the default branch of the fork's parent, the clone's pull request
         * template and its last commit message. Reported through {@link #onPullForm}. Read-only.
         */
        record LoadPullForm(long requestId, Path checkout, RepoRef repo, String defaultBranch, Optional<RepoRef> parent)
                implements Effect {}

        record LoadRemotePullForm(long requestId, RepoRef repo, String head, String base) implements Effect {}

        /** Opens the pull request the user confirmed, reported through {@link #onPullCreated} or {@link #onPullRefused}. */
        record CreatePull(long requestId, RepoRef repo, PullDraft draft) implements Effect {}

        /** Reads what a task did in its worktree, reported through {@link AgentModel#onTaskWork}. Read-only. */
        record LoadTaskWork(long requestId, Path worktree) implements Effect {}

        /** Reads what the clone changes for its diff, reported through {@link #onLocalDiff}. Read-only. */
        record LoadLocalDiff(long requestId, Path checkout) implements Effect {}

        /** Reads one file of the clone for the file viewer, reported through {@link #onFile}. Read-only. */
        record ReadFile(long requestId, Path checkout, String path) implements Effect {}

        /** Searches the clone's files for a text with git grep, reported through {@link #onSearch}. Read-only. */
        record SearchFiles(long requestId, Path checkout, String text) implements Effect {}

        /**
         * Reads the files of {@code branch} on GitHub, or of the default branch when empty, for a repository that is not
         * cloned: the tree through {@link #onRemoteTree}, the README through {@link #onReadme}. Read-only.
         *
         * @param known the commit of the tree on screen: it is not read again while the branch is still there
         * @param blank whether no file is on screen yet, so the first ones show before the rest is read
         */
        record LoadRemoteFiles(
                long requestId, RepoRef repo, Optional<String> branch, Optional<String> known, boolean blank)
                implements Effect {}

        /**
         * Reads who last changed each line of {@code path}: with {@code commit} on GitHub at that commit, otherwise with
         * git in the clone at {@code checkout}. Reported through {@link #onBlame}. Read-only.
         */
        record LoadBlame(long requestId, RepoRef repo, Optional<Path> checkout, String path, Optional<String> commit)
                implements Effect {}

        /** The changed files of commit {@code sha}, read with git in the clone, reported through {@link #onDiff}. */
        record LoadLocalCommitDiff(long requestId, Path checkout, String sha) implements Effect {}

        /** Resolve the ref and path of a GitHub blob link, then read the pinned file. */
        record ReadBlob(long requestId, RepoRef repo, String target) implements Effect {}

        /** Searches GitHub's code, one page from 1, reported through {@link #onCodeSearch}. Read-only. */
        record SearchCode(long requestId, String terms, int page) implements Effect {}

        /** Reads a file the code search found, at the commit searched, reported through {@link #onBlob}. Read-only. */
        record ReadFound(long requestId, RepoRef repo, String path, String commit) implements Effect {}

        /** Reads one file at {@code commit} on GitHub for the file viewer, reported through {@link #onFile}. Read-only. */
        record ReadRemoteFile(long requestId, RepoRef repo, String path, String commit) implements Effect {}

        /**
         * Hands the terminal to the user's editor on {@code path} of the clone at {@code checkout}, then reports back
         * through {@link #onEdited}. gh-luna writes nothing itself: the editor does.
         */
        record EditFile(Path checkout, String path) implements Effect {}

        /**
         * Forks {@code repo} into {@code target}, the user or one of their organisations, after the user confirmed it.
         * Reported through {@link #onRepoActionDone}.
         */
        record CreateFork(long requestId, RepoRef repo, String target, boolean organisation) implements Effect {}

        /**
         * Asks GitHub, for each of {@code forks}, the open pull requests deleting it would close. Each answer comes
         * through {@link #onForkChecked}.
         */
        record CheckForks(long requestId, List<RepoRef> forks) implements Effect {

            public CheckForks {
                forks = List.copyOf(forks);
            }
        }

        /**
         * Runs {@code change} on each of {@code targets}, one after the other, once the user confirmed it. Each target
         * is reported through {@link #onRepoChangeStep}, the whole through {@link #onRepoActionDone}.
         *
         * @param root the scanned folder: a deleted clone must sit strictly inside it
         * @param login the signed-in user: only their own forks are deleted
         * @param force whether a fork is deleted even with open pull requests
         */
        record ChangeRepos(
                long requestId,
                RepoAction.Change change,
                List<RepoAction.Target> targets,
                Path root,
                String login,
                boolean force)
                implements Effect {

            public ChangeRepos {
                targets = List.copyOf(targets);
            }
        }

        /**
         * Deletes the local clone of {@code repo} at {@code folder}, after its name was typed, once GitHub and git both
         * confirm again that the repository is gone. Reported through {@link #onRepoActionDone}.
         */
        record DeleteClone(long requestId, RepoRef repo, Path folder, Path root) implements Effect {}

        /** Opens a GitHub link in the browser. Nothing changes on GitHub. */
        record OpenUrl(String url) implements Effect {}

        /** Reads the issue templates of {@code repo}, reported through {@link #onIssueTemplates}. Read-only. */
        record LoadIssueTemplates(long requestId, RepoRef repo) implements Effect {}

        /** Creates the issue the user confirmed, reported through {@link #onIssueCreated} or {@link #onIssueRefused}. */
        record CreateIssue(long requestId, RepoRef repo, IssueDraft draft, Optional<Integer> parent)
                implements Effect {}

        /**
         * Runs off the UI thread and reports through {@link #onOperationDone}. {@code defaultBranch} is empty when
         * unknown; {@code branch} is the branch a switch goes to; {@code deletions} are what a branch deletion removes, {@code
         * kept} the marked branches it leaves; {@code confirmed} is the clone as a reset's question described it.
         */
        record Run(
                long requestId,
                RepoOperation operation,
                RepoRef repo,
                Optional<Path> path,
                Path root,
                String defaultBranch,
                Optional<String> branch,
                List<BranchDeletion> deletions,
                List<Kept> kept,
                Optional<String> remote,
                Optional<GitStatus> confirmed,
                Optional<RepoRef> forkParent)
                implements Effect {

            public Run {
                deletions = List.copyOf(deletions);
                kept = List.copyOf(kept);
            }
        }

        /**
         * Asks git which branch each of {@code folders} has checked out, reported through {@link
         * AgentModel#onCheckouts}. Each folder comes with the clone it belongs to.
         */
        record ReadCheckouts(long requestId, Map<Path, Path> folders) implements Effect {

            public ReadCheckouts {
                folders = Map.copyOf(folders);
            }
        }

        record Batch(List<Effect> effects) implements Effect {}
    }

    private AppState state;

    /** Whether the histories draw their graph: g changes it for every branch opened after. */
    private boolean graphShown = true;

    /** The stack merge GitHub runs, followed whatever the screen, or its result until the next key. */
    private Optional<StackMerge> stackMerge = Optional.empty();

    /** The coding agents asked, and their popup: kept whatever the screen, as a run goes on behind it. */
    private final AgentModel agents;

    /** The security popup: its keys, its answers, and what it last showed in each repository. */
    private final SecurityModel security;

    /** The discussions of the open repository. */
    private final DiscussionModel discussions;

    /** How long a stack merge waits between two questions to GitHub: often first, then less, as a merge takes time. */
    static final Duration STACK_POLL = Duration.ofSeconds(2);

    static final Duration STACK_POLL_LATER = Duration.ofSeconds(5);

    /** The questions asked at {@link #STACK_POLL} before slowing to {@link #STACK_POLL_LATER}. */
    static final int STACK_POLLS_SOON = 15;

    /** The branch picker a deletion closed, until the picker comes back after it with the pull requests it found. */
    private Optional<RepoPopup.Branches> deletedFrom = Optional.empty();

    /** The clones whose default branch was offered a remote to pull from: Esc is an answer until their remotes change. */
    private final Set<Path> trackingAsked = new HashSet<>();

    /** Whether the remotes changed since the status on screen was read: it may name one that is gone. */
    private boolean remotesChanged;

    /** Ids for repository loads and operations. Shared by all of them, so a result never matches a newer request. */
    private long sequence;

    /** The heads being read again, by request, for the dashboard rows that follow them. */
    private final Map<Long, HeadRead> headReads = new HashMap<>();

    /**
     * The read of a pull request's head right after m merged it, or 0: its answer alone opens {@link PullPopup.CleanUp},
     * so a merged pull request opened again later never does.
     */
    private long headAfterMerge;

    private Optional<CleanedUp> cleanedUp = Optional.empty();

    /**
     * The deletions Enter sent from {@link PullPopup.CleanUp}: the branch and the sessions end in any order, and the
     * pull request says both.
     *
     * @param branchRequest the deletion of the branch, or 0: one sent by b later is not part of it
     */
    private record CleanedUp(
            RepoRef repo, int number, long branchRequest, Optional<Note> branch, Optional<Note> sessions) {}

    /** The read of the comments after the user's own comment was posted: the cursor then goes to it, the newest. */
    private long postedCommentRead;

    /** The reference chosen, while GitHub says whether it is an issue or a pull request. */
    private Optional<ReferenceRead> referenceRead = Optional.empty();

    /**
     * A reference to open, asked of GitHub: what {@code target} is.
     *
     * @param repo the repository open when it was asked
     * @param place where it was asked from ({@link #referencePlace}), where the user must still be
     */
    private record ReferenceRead(long requestId, RepoRef repo, String place, ItemRef target) {}

    /** When a list is read: staleness is measured from it. Tests pin it; the app uses the system clock. */
    private final Clock clock;

    /** The root of every repository opened ({@link Startup#cloneRoot}): a clone made with c never lands in another. */
    private final Path cloneRoot;

    /** Where a new worktree goes, from {@code Y} or for a Write task. */
    private final WorktreeFolders worktreeFolders;

    /** The clone gh-luna was started in, which a scan from below its top never finds. */
    private final Optional<LocalClone> enclosing;

    /** The feed's keyword as last saved, or read at start: another one is saved once typed. */
    private String savedFeedFilter = "";

    public AppModel(Startup startup) {
        this(startup, Clock.systemUTC());
    }

    public AppModel(Startup startup, Clock clock) {
        this.clock = clock;
        this.cloneRoot = startup.cloneRoot();
        this.worktreeFolders = startup.worktrees();
        this.enclosing = startup.enclosing();
        ModelHost host = new Host();
        this.agents = new AgentModel(host, cloneRoot, worktreeFolders, clock);
        this.security = new SecurityModel(host);
        this.discussions = new DiscussionModel(host);
        Optional<RepoRef> current = startup.enclosing().map(LocalClone::repo);
        PickerState picker = PickerState.initial(startup.root(), current, new RepoScope.Personal());
        Screen home = startup.forcePicker() ? Screen.PICKER : Screen.DASHBOARD;
        Dashboard dashboard = Dashboard.initial();
        if (startup.requested().isPresent()) {
            RepoRef requested = startup.requested().get();
            Optional<Path> path =
                    startup.enclosing().filter(clone -> clone.names(requested)).map(LocalClone::path);
            state = new AppState(
                    Screen.REPOSITORY,
                    home,
                    OpenRepo.of(requested, path, cloneRoot),
                    picker,
                    dashboard,
                    Inbox.initial(),
                    Feed.initial(),
                    GlobalSearch.EMPTY,
                    KeyHelp.CLOSED);
        } else if (startup.enclosing().isPresent() && !startup.forcePicker()) {
            LocalClone clone = startup.enclosing().get();
            state = new AppState(
                    Screen.REPOSITORY,
                    home,
                    OpenRepo.of(clone.repo(), Optional.of(clone.path()), cloneRoot),
                    picker,
                    dashboard,
                    Inbox.initial(),
                    Feed.initial(),
                    GlobalSearch.EMPTY,
                    KeyHelp.CLOSED);
        } else {
            state = new AppState(
                    home,
                    home,
                    null,
                    picker,
                    dashboard,
                    Inbox.initial(),
                    Feed.initial(),
                    GlobalSearch.EMPTY,
                    KeyHelp.CLOSED);
        }
    }

    final ProfileModel profiles = new ProfileModel();
    private Caret caret = Caret.END;
    private final AuthorCounts authorCounts = new AuthorCounts();

    public AppState state() {
        return state.withStackMerge(stackMerge)
                .withAgents(agents.state())
                .withProfile(
                        profiles.page,
                        profiles.returnsFrom(profiles.page != null ? Screen.PROFILE : state.screen())
                                ? profiles.back()
                                : "")
                .withAuthorCount(author().flatMap(authorCounts::known))
                .withCaret(caret);
    }

    /** Reads what the author of the item on screen has open, when it is not known. Call it after every change. */
    Effect followAuthor() {
        return authorCounts.follow(author(), this::nextId, now());
    }

    boolean wantsAuthorCount(long requestId) {
        return authorCounts.wants(requestId);
    }

    /** {@code count} is empty when GitHub could not answer: the title of the tile then goes without it. */
    void onAuthorCount(long requestId, Optional<AuthorCount> count) {
        authorCounts.answered(requestId, count, now());
    }

    /** A change made on GitHub moves the counts, which its search sees a little later. */
    private void countAuthorsAgain() {
        authorCounts.expire(now().plus(DISPATCH_DELAY));
    }

    /** The author of the open pull request or issue, else of the item under the cursor of the list on screen. */
    private Optional<AuthorCounts.Author> author() {
        Optional<AuthorCounts.Author> author = switch (state.screen()) {
            case DASHBOARD -> listSelected().map(AppModel::authorOf);
            case REPOSITORY ->
                state.open() == null
                        ? Optional.empty()
                        : shownAuthor(state.open().work());
            default -> Optional.empty();
        };
        return author.filter(found -> !found.login().isBlank() && !found.login().equalsIgnoreCase("ghost"));
    }

    private Optional<AuthorCounts.Author> shownAuthor(RepoWork work) {
        Optional<AuthorCounts.Author> pull =
                work.pull().flatMap(PullScreen::head).map(head -> new AuthorCounts.Author(head.repo(), head.author()));
        return pull.or(() -> work.issue()
                        .flatMap(IssueScreen::head)
                        .map(head -> new AuthorCounts.Author(head.repo(), head.author())))
                .or(() -> listSelected().map(AppModel::authorOf));
    }

    private static AuthorCounts.Author authorOf(WorkItem item) {
        return new AuthorCounts.Author(item.repo(), item.author());
    }

    /** The coding agents: their answers go there. */
    AgentModel agents() {
        return agents;
    }

    SecurityModel security() {
        return security;
    }

    DiscussionModel discussions() {
        return discussions;
    }

    /** What the agents and the security popup may do here, and nothing more. */
    private final class Host implements ModelHost {
        @Override
        public void composeFollowUp() {
            setPopup(PullPopup.Compose.forCopilot());
        }

        @Override
        public Effect refreshAssignment() {
            return Effect.all(loadIssue(EnumSet.of(IssueScreen.Part.HEAD)), loadIssueList(), agents.checkAgents());
        }

        @Override
        public AppState state() {
            return state;
        }

        @Override
        public String typedInto(String value, String added) {
            return AppModel.this.typedInto(value, added);
        }

        @Override
        public String erasedFrom(String value) {
            return AppModel.this.erasedFrom(value);
        }

        @Override
        public String completedIn(String value, List<String> vocabulary) {
            return AppModel.this.completedIn(value, vocabulary);
        }

        @Override
        public void setWork(RepoWork work) {
            setOpen(state.open().withWork(work));
        }

        @Override
        public int width() {
            return width;
        }

        @Override
        public int height() {
            return height;
        }

        @Override
        public long nextId() {
            return AppModel.this.nextId();
        }

        @Override
        public void showScreen(Screen screen, Screen home, OpenRepo open) {
            AppModel.this.showScreen(screen, home, open);
        }

        @Override
        public Effect reloadRepo() {
            return AppModel.this.reloadRepo();
        }

        @Override
        public Effect loadItem() {
            return pullOpen() ? loadPull(PullScreen.Part.all()) : loadIssue(IssueScreen.Part.all());
        }

        @Override
        public Effect loadDashboard() {
            return AppModel.this.loadDashboard(false);
        }

        @Override
        public Effect backTo(Optional<RepoPopup> popup) {
            return AppModel.this.backTo(popup);
        }

        @Override
        public Optional<Path> localClone(RepoRef repo) {
            return AppModel.this.localClone(repo);
        }

        @Override
        public List<LocalClone> clones() {
            List<LocalClone> locals = state.picker().locals();
            return enclosing
                    .filter(clone ->
                            locals.stream().noneMatch(local -> local.path().equals(clone.path())))
                    .map(clone ->
                            Stream.concat(Stream.of(clone), locals.stream()).toList())
                    .orElse(locals);
        }

        @Override
        public boolean changeRunsInOpenRepo() {
            return AppModel.this.changeRunsInOpenRepo();
        }

        @Override
        public Effect openTextLinks(TextLinks list, RepoRef repo) {
            return AppModel.this.openTextLinks(list, repo);
        }

        @Override
        public Effect textLinksCommand(TextLinks list, Command command, int pageRows) {
            return AppModel.this.textLinksCommand(list, command, pageRows);
        }

        @Override
        public Effect readDiff(
                PullPopup.Diff diff, Command command, Function<PullPopup.Diff, Effect> set, Supplier<Effect> close) {
            return switch (command) {
                case QUIT,
                        MOVE_UP,
                        MOVE_DOWN,
                        PAGE_UP,
                        PAGE_DOWN,
                        HOME,
                        END,
                        FOLD,
                        UNFOLD,
                        OPEN,
                        COPY_SHA,
                        CLOSE_OVERLAY -> diffCommand(diff, command, false, set, close);
                default -> Effect.NONE;
            };
        }

        @Override
        public Effect setRepoPopup(Optional<? extends RepoPopup> popup) {
            return AppModel.this.setRepoPopup(popup);
        }

        @Override
        public <T extends RepoPopup> void updateRepoPopup(long requestId, Class<T> kind, UnaryOperator<T> change) {
            AppModel.this.updateRepoPopup(requestId, kind, change);
        }

        @Override
        public void showReader(AppState.Reader reader) {
            setReader(Optional.of(reader));
        }

        @Override
        public void showSortMenu(AppState.SortMenu menu) {
            state = state.withSortMenu(Optional.of(menu));
        }

        @Override
        public Effect openLinkedPull(ItemRef pull) {
            if (state.open().work().detailOpen()) {
                return openItem(pull.repo(), WorkItem.Kind.PULL_REQUEST, pull.number());
            }
            if (AppModel.this.changeRunsInOpenRepo()) {
                setOpen(state.open().withNote(Optional.of(Note.refused(WAIT))));
                return Effect.NONE;
            }
            return openOverPage(pull.repo(), WorkItem.Kind.PULL_REQUEST, pull.number());
        }

        @Override
        public Effect openPull(int number) {
            OpenRepo open = state.open();
            setOpen(open.withWork(
                    open.work().withSection(Section.PULLS).withPull(Optional.of(PullScreen.opening(number, false)))));
            return loadPull(PullScreen.Part.all());
        }

        @Override
        public Optional<Effect> linkCommand(Command command, int visible, int scroll, IntFunction<Effect> scrollTo) {
            return AppModel.this.linkCommand(command, visible, scroll, scrollTo);
        }

        @Override
        public void sessionsCleanedUp(Note outcome) {
            AppModel.this.sessionsCleanedUp(outcome);
        }

        @Override
        public Effect closeOverlay() {
            return AppModel.this.closeOverlay();
        }
    }

    /**
     * Loads the picker, and whatever the first screen shows: the repository, or the dashboard with the inbox, whose
     * unread threads the header counts. Elsewhere the inbox is read the first time it is shown.
     */
    public Effect start() {
        Effect picker = load();
        return switch (state.screen()) {
            case REPOSITORY -> new Effect.Batch(List.of(picker, reloadRepo()));
            case DASHBOARD -> new Effect.Batch(List.of(picker, loadDashboard(false), loadInbox()));
            case SEARCH, INBOX, FEED, PICKER, PROFILE, AGENTS -> picker;
        };
    }

    public Effect update(Action action) {
        return update(action, DEFAULT_PAGE_ROWS);
    }

    public Effect update(Action action, int pageRows) {
        return update(action, pageRows, width, height);
    }

    /** The terminal size lets the comment popup stop scrolling at the last row of the comment. */
    public Effect update(Action action, int pageRows, int width, int height) {
        this.width = width;
        this.height = height;
        Optional<Action> edited = atCaret(action);
        if (edited.isEmpty()) {
            return Effect.NONE;
        }
        Effect effect = updated(edited.get(), pageRows);
        if (typedText().isEmpty()) {
            caret = Caret.END;
        }
        return effect;
    }

    /**
     * The keys that act inside the text typed: the arrows move its caret and need nothing else, so the result is then
     * empty. Delete erases after the caret, as Backspace does one step further. Any other key is given back.
     */
    private Optional<Action> atCaret(Action action) {
        if (action != Command.FOLD && action != Command.UNFOLD && action != Command.DELETE) {
            return Optional.of(action);
        }
        Optional<String> typed = typedText();
        if (typed.isEmpty()) {
            return Optional.of(action);
        }
        String text = typed.get();
        if (action == Command.DELETE) {
            // Delete removes the row under the cursor in these, whatever is typed
            boolean removesRow = agents.state().popup().isEmpty()
                    && !state.helpVisible()
                    && state.repoPopup()
                            .filter(popup -> popup instanceof RepoPopup.Branches
                                    || popup instanceof RepoPopup.Tags
                                    || popup instanceof RepoPopup.Topics)
                            .isPresent();
            if (removesRow || caret.atEnd(text)) {
                return Optional.of(action);
            }
            caret = caret.right(text);
            return Optional.of(Command.BACKSPACE);
        }
        caret = action == Command.FOLD ? caret.left(text) : caret.right(text);
        return Optional.empty();
    }

    /** The one-line text the keys type into, in the order {@code GhLunaApp.modeOf} looks for it. Empty for an editor. */
    private Optional<String> typedText() {
        Optional<String> finding =
                TextSearch.shown(state()).filter(TextSearch::typing).map(TextSearch::keyword);
        if (state.jump().isPresent()) {
            return finding;
        }
        if (profiles.page != null && !state.helpVisible() || state.doctor().isPresent() || state.quitAsked()) {
            return Optional.empty();
        }
        if (agents.state().popup().isPresent()) {
            return agents.state().popup().get() instanceof AgentPopup.Models picking
                    ? Optional.of(picking.filter())
                    : finding;
        }
        if (state.helpVisible()) {
            return Optional.of(state.help()).filter(KeyHelp::typing).map(KeyHelp::keyword);
        }
        if (state.typingRepoName()) {
            return state.repoAction().map(action -> switch (action) {
                case RepoAction.Delete delete -> delete.typed();
                case RepoAction.Bulk bulk -> bulk.typed();
                default -> "";
            });
        }
        if (state.choosingContext()) {
            return state.dashboard().context().chooser().map(DashboardContext.Chooser::login);
        }
        if (typingScope()) {
            return Optional.of(state.picker().context().slug());
        }
        if (state.editingText()) {
            return state.savedReplies().map(SavedReplies::filter);
        }
        if (!filtering()) {
            return Optional.empty();
        }
        return finding.or(this::typedInRepoPopup).or(this::typedInDetailPopup).or(() -> {
            PickerState picker = state.picker();
            return state.screen() == Screen.PICKER
                    ? Optional.of(picker.filter())
                    : focusedFilter().map(ListFilter::keyword);
        });
    }

    private Optional<String> typedInRepoPopup() {
        return state.repoPopup().flatMap(popup -> switch (popup) {
            case RepoPopup.Branches branches -> Optional.of(branches.filter());
            case RepoPopup.GitHubBranches branches -> Optional.of(branches.filter());
            case RepoPopup.Workflows workflows -> Optional.of(workflows.filter());
            case RepoPopup.Tags tags -> Optional.of(tags.filter());
            case RepoPopup.Topics topics -> Optional.of(topics.filter());
            case RepoPopup.GitDetails details -> details.config().map(RepoPopup.Config::filter);
            case RepoPopup.CloneGraph clone
            when clone.picking().isPresent() -> clone.picking().map(RepoPopup.RefPicker::filter);
            case RepoPopup.CommitLog log -> log.search().map(CommitSearch::keyword);
            case RepoPopup.FindFile find -> Optional.of(find.filter());
            case RepoPopup.Search search -> Optional.of(search.query());
            case SecurityPopup security ->
                security.dismissal()
                        .filter(SecurityPopup.Dismissal::typing)
                        .map(SecurityPopup.Dismissal::comment)
                        .or(() -> Optional.of(security.filter().keyword()));
            default -> AppState.lineInput(Optional.of(popup)).map(RepoPopup.LineInput::current);
        });
    }

    private Optional<String> typedInDetailPopup() {
        return state.detailPopup().flatMap(popup -> switch (popup) {
            case PullPopup.Labels labels -> Optional.of(labels.filter());
            case PullPopup.Transfer transfer -> Optional.of(transfer.filter());
            case PullPopup.Base base -> Optional.of(base.filter());
            case PullPopup.LinkBranch branch -> branch.picking().map(PullPopup.Base::filter);
            default -> Optional.empty();
        });
    }

    private Effect updated(Action action, int pageRows) {
        if (state.jump().isPresent()) {
            return overJump(action);
        }
        forgetProfiles();
        if (profiles.page != null) {
            Optional<Effect> over = overProfile(action, pageRows);
            if (over.isPresent()) {
                return over.get();
            }
            if (profiles.page.packages() != null || action == Command.PUSH) {
                return profiles.packages(
                        action, pageRows, nextId(), state.picker().login());
            }
            if (action == Command.CLOSE_OVERLAY && profiles.returnsFrom(Screen.PROFILE)) {
                return backToProfile();
            }
            if (action == Command.WITHDRAW_REVIEW && profiles.page.data() != null) {
                var profile = profiles.page.data();
                profiles.leave(state, Screen.FEED);
                state = new AppState(
                        Screen.FEED,
                        Screen.FEED,
                        null,
                        state.picker().withContext(Context.closed()),
                        state.dashboard(),
                        state.inbox(),
                        state.feed(),
                        state.search(),
                        KeyHelp.CLOSED);
                return showSource(new FeedSource.PublicProfile(profile.login(), profile.organisation()));
            }
            if (action == Command.OPEN) return openProfileEntry();
            return profiles.act(action, pageRows, nextId());
        }
        if (state.screen() == Screen.PICKER
                && !state.helpVisible()
                && !state.quitAsked()
                && state.sortMenu().isEmpty()
                && state.repoAction().isEmpty()
                && agents.state().popup().isEmpty()
                && state.doctor().isEmpty()
                && action == (state.picker().context().open() ? Command.COMPLETE : Command.LINKED))
            return ProfileModel.owner(state.picker())
                    .map(login -> profiles.show(nextId(), login))
                    .orElse(Effect.NONE);
        Place before = place();
        Screen home = state.home();
        // A finished stack merge was on screen: the key read it, so it goes
        Optional<StackMerge> seen = stackMerge.filter(StackMerge::done);
        Effect acted = act(action, pageRows);
        forgetProfiles();
        Effect effect = withFeedFilterSaved(acted);
        if (seen.isPresent() && stackMerge.equals(seen)) {
            stackMerge = Optional.empty();
        }
        if (!place().equals(before)) {
            dropBulkNote(before);
        }
        // The list shows how each run ended, whichever way it came on screen
        if (state.onAgents() && !place().equals(before)) {
            agents.shownAgain();
        }
        offerTracking();
        return withCommitsShown(withFeedShown(before.screen(), home, effect));
    }

    /**
     * The keys that do the same on a profile as on every screen: quit, the help and the doctor. Each opens over the
     * profile and takes the keys until it closes. Empty for a key of the profile itself.
     */
    private Optional<Effect> overProfile(Action action, int pageRows) {
        if (action == Command.EXIT) {
            return Optional.of(Effect.QUIT);
        }
        if (state.quitAsked() || state.doctor().isPresent() || state.helpVisible() || action == Command.DOCTOR) {
            return Optional.of(act(action, pageRows));
        }
        if (action == Command.QUIT || action == Command.REVIEWERS) {
            state = state.withQuitAsked(true);
            return Optional.of(Effect.NONE);
        }
        if (action == Command.TOGGLE_HELP) {
            state = state.withHelp(KeyHelp.opened());
            return Optional.of(Effect.NONE);
        }
        return Optional.empty();
    }

    /** Drops the way back to a profile once the user went to another home; its activity gives the feed back. */
    private void forgetProfiles() {
        profiles.leftBehind(state).ifPresent(feed -> setFeed(feed.interrupted()));
    }

    /**
     * Esc from what a profile opened: the profile again, over the screen it was opened from. Only what the profile
     * replaced comes back as it was. The dashboard, the inbox and the search stay as they are now, since a change may
     * have moved their rows meanwhile, and what waited for an answer then is read again, since the answer was dropped.
     */
    private Effect backToProfile() {
        ProfileModel.Step step = profiles.restore();
        // A profile opened from another one replaced nothing under it
        if (step.destination() == Screen.PROFILE) {
            return Effect.NONE;
        }
        AppState now = state;
        AppState left = step.state();
        boolean scoped = step.destination() == Screen.PICKER;
        state = left.withDashboard(now.dashboard())
                .withInbox(now.inbox())
                .withSearch(now.search())
                .withFeed(step.destination() == Screen.FEED ? left.feed().interrupted() : now.feed())
                .withPicker(
                        scoped
                                ? left.picker()
                                : now.picker().withContext(left.picker().context()));
        List<Effect> effects = new ArrayList<>();
        if (scoped) {
            // An id after those of the other scope, whose answers may still come; the scope dialog stays open
            setPicker(left.picker()
                    .withReload(now.picker().requestId() + 1)
                    .withContext(left.picker().context()));
            PickerState picker = state.picker();
            effects.add(new Effect.Load(picker.requestId(), picker.root(), picker.scope()));
        }
        if (state.screen() == Screen.REPOSITORY) {
            effects.add(reloadRepo());
            effects.add(backTo(state.open().work().popup()));
        }
        return Effect.all(effects);
    }

    /**
     * Leaving the feed for another home screen means its new events were seen. Coming back to it reads it again when the
     * wait before the next read ended meanwhile, since that read was skipped while the feed was hidden.
     */
    private Effect withFeedShown(Screen screen, Screen home, Effect effect) {
        if (home == Screen.FEED && state.home() != Screen.FEED) {
            setFeed(state.feed().seen());
        }
        Feed feed = state.feed();
        if (screen == Screen.FEED
                || state.screen() != Screen.FEED
                || !feed.asked()
                || feed.loading()
                || feed.waitId() != 0) {
            return effect;
        }
        Effect read = loadFeed();
        return Effect.all(effect, read);
    }

    /**
     * The commits of the last year and who made them are read when the overview shows and they are due. Leaving the
     * repository's screens drops a read still waiting for GitHub: it is due again for the next visit.
     */
    private Effect withCommitsShown(Effect effect) {
        if (state.open() == null) {
            return effect;
        }
        YearCommits commits = state.open().work().commits();
        TopCommitters committers = state.open().work().committers();
        if (state.screen() != Screen.REPOSITORY) {
            if (commits.requestId() != 0) {
                setCommits(commits.stale());
            }
            if (committers.requestId() != 0) {
                setCommitters(committers.stale());
            }
            return effect;
        }
        if (!onOverview()) {
            return effect;
        }
        Effect shown = commits.due() ? Effect.all(effect, loadYearCommits()) : effect;
        return committers.due() ? Effect.all(shown, loadCommitters()) : shown;
    }

    private Effect loadYearCommits() {
        long id = nextId();
        setCommits(state.open().work().commits().requesting(id));
        return new Effect.LoadYearCommits(id, state.open().repo());
    }

    private Effect loadCommitters() {
        long id = nextId();
        setCommitters(state.open().work().committers().requesting(id));
        return new Effect.LoadCommitActivity(id, state.open().repo());
    }

    private void setCommitters(TopCommitters committers) {
        setOpen(state.open().withWork(state.open().work().withCommitters(committers)));
    }

    private boolean wantsCommitters(long requestId) {
        return state.open() != null && state.open().work().committers().waitsFor(requestId);
    }

    private void setCommits(YearCommits commits) {
        setOpen(state.open().withWork(state.open().work().withCommits(commits)));
    }

    /** Whether a count of commits is still of use: the wait for GitHub to finish it stops when it is not. */
    public boolean wantsCount(long requestId) {
        return wantsYearCommits(requestId)
                || wantsCommitters(requestId)
                || state.open() != null
                        && state.open().work().popup().orElse(null) instanceof RepoPopup.CommitActivity activity
                        && waitsFor(activity, requestId);
    }

    boolean wantsYearCommits(long requestId) {
        return state.open() != null && state.open().work().commits().waitsFor(requestId);
    }

    /** The commits of the last year, or GitHub still counting them. */
    public void onYearCommits(long requestId, ActivityClient.Read read) {
        if (wantsYearCommits(requestId)) {
            setCommits(state.open().work().commits().answered(read));
        }
    }

    public void onYearCommitsFailure(long requestId, String message) {
        if (wantsYearCommits(requestId)) {
            setCommits(state.open().work().commits().failed(message));
        }
    }

    /**
     * The feed's keyword is saved once it is no longer typed and differs from the one saved: Enter, a move and Esc end
     * the typing, so a keyword half typed is never saved.
     */
    private Effect withFeedFilterSaved(Effect effect) {
        if (profiles.returnsFrom(Screen.FEED)) return effect;
        ListFilter filter = state.feed().filter();
        if (filter.typing() || filter.keyword().equals(savedFeedFilter)) {
            return effect;
        }
        savedFeedFilter = filter.keyword();
        Effect save = new Effect.SaveFeedFilter(savedFeedFilter);
        return Effect.all(effect, save);
    }

    /** The sessions on GitHub taken off the agents screen in earlier runs, given before the screen starts. */
    public void restoreHiddenSessions(Map<String, Instant> hidden) {
        agents.restoreHidden(hidden);
    }

    /** The keyword an earlier run saved: the feed starts filtered with it, and it is not saved again unchanged. */
    public void restoreFeedFilter(String keyword) {
        setFeed(state.feed().withFilter(ListFilter.initial().withKeyword(keyword.strip(), false)));
        savedFeedFilter = state.feed().filter().keyword();
    }

    /** The feed's keyword could not be saved: it stays for this run, and the feed says why. */
    public void onFeedFilterUnsaved(String message) {
        setFeed(state.feed().withNote(Optional.of(Note.refused("Filter kept for this run only: " + message))));
    }

    /** Where the user is: a bulk note belongs to the place it was given on. */
    private record Place(Screen screen, Optional<RepoRef> repo, Optional<Section> section, boolean detail) {}

    private Place place() {
        if (state.screen() != Screen.REPOSITORY || state.open() == null) {
            return new Place(state.screen(), Optional.empty(), Optional.empty(), false);
        }
        RepoWork work = state.open().work();
        return new Place(
                state.screen(), Optional.of(state.open().repo()), Optional.of(work.section()), work.detailOpen());
    }

    /**
     * Leaving a screen drops what its last bulk change reported there, so the summary does not wait for the next visit.
     * Only the screen left loses its note: a change still running elsewhere reports when the user comes back to it.
     */
    private void dropBulkNote(Place left) {
        switch (left.screen()) {
            case DASHBOARD -> {
                Dashboard dashboard = state.dashboard();
                if (dashboard.bulk().note().isPresent()) {
                    setDashboard(dashboard.withBulk(dashboard.bulk().withNote(Optional.empty())));
                }
            }
            case INBOX -> {
                Inbox inbox = state.inbox();
                if (inbox.triage().note().isPresent()) {
                    setInbox(inbox.withTriage(inbox.triage().withNote(Optional.empty())));
                }
            }
            case FEED -> setFeed(state.feed().withNote(Optional.empty()));
            case REPOSITORY -> {
                // The note shows above the pull requests and the issues, not on an open item
                OpenRepo open = state.open();
                boolean list = left.section()
                                .filter(section -> section == Section.PULLS || section == Section.ISSUES)
                                .isPresent()
                        && !left.detail();
                if (list
                        && open != null
                        && left.repo().equals(Optional.of(open.repo()))
                        && open.work().bulk().note().isPresent()) {
                    setOpen(open.withWork(
                            open.work().withBulk(open.work().bulk().withNote(Optional.empty()))));
                }
            }
            case SEARCH -> state = state.withSearch(state.search().withNote(Optional.empty()));
            case PICKER, PROFILE, AGENTS -> {}
        }
    }

    private Effect act(Action action, int pageRows) {
        if ((state.quitAsked() || state.doctor().isPresent()) && !(action instanceof Command)) {
            return Effect.NONE;
        }
        if (agents.state().popup().isPresent()
                && !(action instanceof Command)
                && TextSearch.shown(state()).filter(TextSearch::typing).isEmpty()) {
            return switch (action) {
                case Action.Type typed -> agents.typeQuestion(new String(Character.toChars(typed.codePoint())));
                case Action.Paste paste -> agents.typeQuestion(paste.text());
                default -> Effect.NONE;
            };
        }
        if (!(action instanceof Command)
                && !(state.editingText() && (action instanceof Action.Type || action instanceof Action.Paste))
                && discussions
                        .shownDiscussion()
                        .filter(screen -> screen.edit().active())
                        .isPresent()) return Effect.NONE;
        // The text under the list of its links must not move, nor open a link, while the list covers it
        if (!(action instanceof Command) && TextLinks.shown(state, width).isPresent()) {
            return Effect.NONE;
        }
        return switch (action) {
            case Command.PASTE -> pasteClipboard();
            case Command command -> command(command, Math.max(1, pageRows));
            case Action.Type typed -> type(typed.codePoint());
            case Action.Paste paste -> paste(paste.text());
        };
    }

    private Effect openPerson(String url) {
        if (state.screen() != Screen.REPOSITORY || state.editingText() || movedOnFromReference()) return Effect.NONE;
        return profiles.show(nextId(), url.substring(url.lastIndexOf("/") + 1));
    }

    /** The key @ on a pull request or an issue: the author of the description or the comment under the cursor. */
    private Effect openSelectedAuthor() {
        DetailScreen detail = state.open().work().detail().orElseThrow();
        List<Comment> rows = detail.conversation();
        if (rows.isEmpty() || detail.proposed().isPresent()) {
            return Effect.NONE;
        }
        return openAuthor(rows.get(detail.clampedCursor()).author());
    }

    /** The profile of who wrote an entry of a conversation; Esc comes back to the entry, or to the reader. */
    private Effect openAuthor(String author) {
        if (!ProfileModel.profiled(author)) {
            return refuseInConversation((author.isBlank() ? "ghost" : author) + " has no profile");
        }
        return movedOnFromReference() ? refuseInConversation(WAIT) : profiles.show(nextId(), author);
    }

    private Effect refuseInConversation(String reason) {
        Optional<Note> note = Optional.of(Note.refused(reason));
        RepoWork work = state.open().work();
        if (work.detail().isPresent()) {
            updateDetail(current -> current.withNote(note));
        } else {
            setOpen(state.open().withWork(work.withDiscussion(work.discussion().map(screen -> screen.withNote(note)))));
        }
        return Effect.NONE;
    }

    private record PendingDiscussion(long id, int number, Optional<String> focus, Optional<String> title) {}

    private Effect fromHome(RepoRef repo, int number, Optional<String> title, Screen home) {
        Effect load = openOverview(repo, home);
        pendingDiscussion =
                Optional.of(new PendingDiscussion(state.open().requestId(), number, Optional.empty(), title));
        return load;
    }

    private Optional<PendingDiscussion> pendingDiscussion = Optional.empty();

    private Effect jump(TextLinks.Destination target) {
        if (movedOnFromReference()) return Effect.NONE;
        setReader(Optional.empty());
        OpenRepo left = state.open();
        setOpen(OpenRepo.of(target.repo(), localClone(target.repo()), cloneRoot)
                .withWork(RepoWork.initial().returningTo(left)));
        Effect load = reloadRepo();
        if (target.discussion() > 0)
            pendingDiscussion = Optional.of(new PendingDiscussion(
                    state.open().requestId(), target.discussion(), target.focus(), Optional.empty()));
        return load;
    }

    private Optional<TextLinks.Destination> discussionDestination(String url) {
        return TextLinks.Destination.parse(url)
                .filter(target -> state.screen() == Screen.REPOSITORY
                        && (target.discussion() > 0
                                || discussions.shownDiscussion().isPresent()));
    }

    private Effect directJump(String url, TextLinks.Destination target) {
        long id = nextId();
        state = state.withJump(Optional.of(new CodeJump.Loading(url, id, target)));
        if (target.runId() > 0) return new Effect.LoadRun(id, target.repo(), target.runId());
        if (target.sha().isPresent())
            return new Effect.LoadCommitDiff(id, target.repo(), target.sha().get());
        return new Effect.ReadBlob(id, target.repo(), target.file().orElseThrow());
    }

    private Effect showJump(CodeJump jump) {
        state = state.withJump(Optional.of(jump));
        return Effect.NONE;
    }

    void onBlob(long id, ContentClient.Blob blob) {
        if (state.jump().orElse(null) instanceof CodeJump.Loading read && read.id() == id)
            showJump(CodeJump.File.open(read, blob, width, height));
    }

    /** The viewer of a file or a commit covers every screen: it takes the keys, and the text typed to find in it. */
    private Effect overJump(Action action) {
        boolean finding = TextSearch.shown(state()).filter(TextSearch::typing).isPresent();
        return switch (action) {
            case Command.PASTE -> finding ? pasteClipboard() : Effect.NONE;
            case Command command ->
                textSearchCommand(command)
                        .orElseGet(() -> jumpCommand(state.jump().orElseThrow(), command));
            case Action.Type typed -> finding ? type(typed.codePoint()) : Effect.NONE;
            case Action.Paste paste -> finding ? paste(paste.text()) : Effect.NONE;
        };
    }

    private Effect jumpCommand(CodeJump jump, Command command) {
        if (command == Command.COPILOT && state.screen() == Screen.SEARCH && jump instanceof CodeJump.File file) {
            return openSelectedRepository(file.links().repo().flatMap(RepoRef::parse));
        }
        if (command == Command.OPEN_BROWSER) return new Effect.OpenUrl(jump.url());
        if (command == Command.QUIT || command == Command.EXIT) return Effect.QUIT;
        if (command == Command.CLOSE_OVERLAY) {
            state = state.withJump(Optional.empty());
            return Effect.NONE;
        }
        if (jump instanceof CodeJump.Diff d)
            return switch (command) {
                case MOVE_UP, MOVE_DOWN, PAGE_UP, PAGE_DOWN, HOME, END, FOLD, UNFOLD, MARK, COPY_SHA, OPEN ->
                    diffCommand(d.diff(), command, true, value -> showJump(d.moved(value)), () -> Effect.NONE);
                default -> Effect.NONE;
            };
        if (jump instanceof CodeJump.File f) {
            var file = f.file();
            if (command == Command.FOLD || command == Command.UNFOLD)
                return showJump(f.moved(file.shifted(command == Command.FOLD ? -SHIFT : SHIFT)));
            int visible = AppView.readerRows(height);
            var step = scrollStep(command, Math.max(1, visible - 1));
            if (step.isPresent()) {
                int rows = file.laidOut()
                        ? CommentText.layout(file.text().orElseThrow(), AppView.readerTextWidth(width), f.links())
                                .size()
                        : file.lineCount();
                return showJump(f.moved(file.scrolledTo(file.scroll() + step.getAsInt(), rows - visible)));
            }
        }
        return Effect.NONE;
    }

    private Optional<Effect> openLink(CommentText.Link link) {
        String url = link.target();
        if (link.mention()) return Optional.of(openPerson(url));
        return TextLinks.Destination.directLink(url)
                .map(target -> directJump(url, target))
                .or(() -> discussionDestination(url).map(this::jump))
                .or(() -> referenceOnScreen(url).map(this::openReference));
    }

    /** The issue or pull request {@code url} leads to, in any repository, when a repository is on screen. */
    private Optional<ItemRef> referenceOnScreen(String url) {
        if (state.screen() != Screen.REPOSITORY || state.open() == null) {
            return Optional.empty();
        }
        return CommentText.numbered(url)
                .flatMap(numbered ->
                        RepoRef.parse(numbered.repo()).map(repo -> new ItemRef(sameCase(repo), numbered.number())));
    }

    /** The open repository for a name that differs from it only in case, as a reference may write it. */
    private RepoRef sameCase(RepoRef repo) {
        RepoRef open = state.open().repo();
        return open.fullName().equalsIgnoreCase(repo.fullName()) ? open : repo;
    }

    /**
     * Opens the reference in place of what is on screen, which Esc brings back: a pull request or an issue, a release,
     * an alert, a file or the README. It opens in this repository, or in its own. A short reference does not say which
     * it is, so GitHub is asked first ({@link Effect.ResolveReference}).
     */
    private Effect openReference(ItemRef target) {
        Optional<DetailScreen> shown = state.open().work().detail();
        RepoRef repo = state.open().repo();
        String name = (target.repo().equals(repo) ? "" : target.repo().fullName()) + "#" + target.number();
        if (shown.isPresent()
                && target.repo().equals(repo)
                && target.number() == shown.get().number()) {
            setReader(Optional.empty());
            updateDetail(current -> current.withNote(Optional.of(Note.info(name + " is the one on screen"))));
            return Effect.NONE;
        }
        boolean waits = shown.map(detail ->
                        detail.proposed().isPresent() || detail.running().isPresent())
                .orElseGet(this::movedOnFromReference);
        if (waits) {
            referenceNote(Note.refused(WAIT));
            return Effect.NONE;
        }
        long id = nextId();
        referenceRead = Optional.of(new ReferenceRead(id, repo, referencePlace(), target));
        referenceNote(Note.info("Opening " + name));
        return new Effect.ResolveReference(id, target.repo(), target.number());
    }

    /**
     * Where a reference is opened from, which must not have changed when GitHub answers: the pull request or issue on
     * screen, the text whose links {@code ]} chooses, or else the tab.
     */
    private String referencePlace() {
        OpenRepo open = state.open();
        return open.work()
                .detail()
                .map(detail -> "#" + detail.number())
                .or(() -> open.work().discussion().map(screen -> "discussion:" + screen.number()))
                .or(() -> LinkedText.of(state, width).map(LinkedText::place))
                .orElseGet(() -> "tab:" + open.work().section());
    }

    /** A note where the text a reference was opened from shows one: the item, the release or alert page, or the tab. */
    private void referenceNote(Note note) {
        OpenRepo open = state.open();
        if (open.work().detailOpen()) {
            updateDetail(current -> current.withNote(Optional.of(note)));
            return;
        }
        if (discussions.shownDiscussion().isPresent()) {
            discussions.note(note);
            return;
        }
        switch (state.repoPopup().orElse(null)) {
            case RepoPopup.ReleasePage page -> setRepoPopup(page.withNote(Optional.of(note)));
            case SecurityPopup security
            when security.page().isPresent() ->
                setRepoPopup(security.withPage(security.page().map(page -> page.withNote(Optional.of(note)))));
            case null, default -> setOpen(open.withNote(Optional.of(note)));
        }
    }

    /** GitHub said what the reference is: it opens, unless the user has left the place it was chosen. */
    public Effect onReference(long requestId, WorkItem.Kind kind) {
        Optional<ItemRef> asked = agents.answeredInConversation(requestId);
        if (asked.isPresent()) {
            return agents.openFromConversation(asked.get(), kind);
        }
        Optional<ReferenceRead> read = answeredReference(requestId);
        if (read.isEmpty() || movedOnFromReference()) {
            return Effect.NONE;
        }
        setReader(Optional.empty());
        ItemRef target = read.get().target();
        if (kind == WorkItem.Kind.DISCUSSION) {
            if (state.open().work().detailOpen()) updateDetail(current -> current.withNote(Optional.empty()));
            else setOpen(withoutOpeningNote(state.open()));
            return jump(new TextLinks.Destination(target.repo(), target.number()));
        }
        return state.open().work().detailOpen()
                ? openItem(target.repo(), kind, target.number())
                : openOverPage(target.repo(), kind, target.number());
    }

    /**
     * Whether the user began something else since choosing the reference: opening the reference now would drop the text being
     * written, or the answer of the change that runs.
     */
    private boolean movedOnFromReference() {
        OpenRepo open = state.open();
        Optional<DetailScreen> detail = open.work().detail();
        if (detail.isEmpty()) {
            return detailBusy(open)
                    || open.proposed().isPresent()
                    || state.repoPopup().filter(popup -> !popup.readOnly()).isPresent();
        }
        return detailBusy(open)
                || detail.get().proposed().isPresent()
                || detail.get().popup().isPresent()
                || state.repoPopup().isPresent();
    }

    /**
     * Opens a reference read from a release, an alert, a file or the README: the repository as it is, with that page, is
     * kept on the new item's screen, and Esc brings it back where it was, scroll and chosen link included.
     */
    private Effect openOverPage(RepoRef repo, WorkItem.Kind kind, int number) {
        OpenRepo left = withoutOpeningNote(state.open());
        boolean pull = kind == WorkItem.Kind.PULL_REQUEST;
        DetailScreen screen = pull
                ? PullScreen.opening(number, false).withLeft(Optional.of(left))
                : IssueScreen.opening(number, false).withLeft(Optional.of(left));
        if (repo.equals(left.repo())) {
            setOpen(left.withWork(left.work()
                    .withPopup(Optional.empty())
                    .withReadme(left.work().readme().withFocus(false))));
            return show(screen);
        }
        RepoWork work = RepoWork.initial().withSection(pull ? Section.PULLS : Section.ISSUES);
        work = screen instanceof PullScreen opened
                ? work.withPull(Optional.of(opened))
                : work.withIssue(Optional.of((IssueScreen) screen));
        setOpen(OpenRepo.of(repo, localClone(repo), cloneRoot).withWork(work));
        // reloadRepo also asks GitHub for the pull request or the issue, since the work now holds it
        return reloadRepo();
    }

    public void onReferenceFailure(long requestId, String message) {
        Optional<ItemRef> asked = agents.answeredInConversation(requestId);
        if (asked.isPresent()) {
            agents.noteInRun("Cannot open " + agents.conversationName(asked.get()) + ": " + message);
            return;
        }
        answeredReference(requestId)
                .ifPresent(read -> referenceNote(Note.refused("Cannot open "
                        + (read.target().repo().equals(read.repo())
                                ? ""
                                : read.target().repo().fullName())
                        + "#" + read.target().number() + ": " + message)));
    }

    /**
     * Asks GitHub what the pull requests and issues the conversation on screen mentions are, once the item and its
     * conversation are in, and again only when the references changed: J lists them with the linked items.
     */
    private Effect askMentions() {
        if (state.open() == null) {
            return Effect.NONE;
        }
        Optional<DetailScreen> shown = state.open().work().detail();
        if (shown.isEmpty() || !shown.get().conversationRead()) {
            return Effect.NONE;
        }
        DetailScreen detail = shown.get();
        RepoRef repo = state.open().repo();
        List<ItemRef> references = detail.conversation().stream()
                .flatMap(comment -> CommentText.mentions(comment.body(), repo.fullName()).stream())
                .map(numbered -> RepoRef.parse(numbered.repo()).map(owner -> new ItemRef(owner, numbered.number())))
                .flatMap(Optional::stream)
                .filter(reference -> !(reference.repo().equals(repo) && reference.number() == detail.number()))
                .distinct()
                .limit(IssueClient.MENTIONS_LIMIT)
                .toList();
        if (detail.mentions().covers(references)) {
            return Effect.NONE;
        }
        if (references.isEmpty()) {
            updateDetail(current -> current.withMentions(new Mentions(references, 0, Optional.of(List.of()))));
            return Effect.NONE;
        }
        long id = nextId();
        updateDetail(current -> current.withMentions(
                new Mentions(references, id, current.mentions().items())));
        return new Effect.ResolveMentions(id, references);
    }

    /** GitHub said what the references of the conversation are: kept unless the user has left the item since. */
    public void onMentions(long requestId, List<Linked> mentioned) {
        if (agents.updatedConversationList(requestId, list -> list.answered(requestId, mentioned))) {
            return;
        }
        if (textLinksAsked(requestId)) {
            setRepoTextLinks(state.open().work().textLinks().map(list -> list.answered(requestId, mentioned)));
            return;
        }
        if (state.open() != null && state.open().work().detail().isPresent()) {
            updateDetail(current -> current.withMentions(current.mentions().answered(requestId, mentioned)));
        }
    }

    /** The references could not be read: a text's list keeps its rows without titles, with {@code message}. */
    public void onMentionsFailure(long requestId, String message) {
        if (agents.updatedConversationList(requestId, list -> list.failed(requestId, message))) {
            return;
        }
        if (textLinksAsked(requestId)) {
            setRepoTextLinks(state.open().work().textLinks().map(list -> list.failed(requestId, message)));
            return;
        }
        onMentionsFailure(requestId);
    }

    /** Whether {@code requestId} is the read the list of a text's links waits for: one closed since is dropped. */
    private boolean textLinksAsked(long requestId) {
        return state.open() != null
                && state.open()
                        .work()
                        .textLinks()
                        .filter(list -> list.requestId() == requestId)
                        .isPresent();
    }

    /** The references could not be read: J lists the linked items alone, and a later read of the item tries again. */
    public void onMentionsFailure(long requestId) {
        if (state.open() != null && state.open().work().detail().isPresent()) {
            updateDetail(current ->
                    current.mentions().requestId() == requestId ? current.withMentions(Mentions.NONE) : current);
        }
    }

    private Optional<ReferenceRead> answeredReference(long requestId) {
        Optional<ReferenceRead> read = referenceRead.filter(pending -> pending.requestId() == requestId);
        if (read.isEmpty()) {
            return Optional.empty();
        }
        referenceRead = Optional.empty();
        boolean still = state.screen() == Screen.REPOSITORY
                && state.open() != null
                && state.open().repo().equals(read.get().repo())
                && referencePlace().equals(read.get().place());
        return still ? read : Optional.empty();
    }

    /** The scroll that puts the README's last row at the bottom of its tile. */
    private int readmeLast() {
        RepoWork work = state.open().work();
        return work.readme().rows(AppView.readmeWidth(width)).size() - AppView.readmeRows(state.open(), width, height);
    }

    /**
     * The keys of the link chosen in a release's notes, an alert's text, a Markdown file or the README: ] and [ choose
     * one and scroll it into the {@code visible} rows from {@code scroll}, through {@code scrollTo}; then Enter opens an
     * issue or a pull request here, as in the comment popup, o opens the link on GitHub (O copies it) and Esc lets it
     * go. Empty for any other key, and for these without a chosen link: the page handles them.
     */
    private Optional<Effect> linkCommand(Command command, int visible, int scroll, IntFunction<Effect> scrollTo) {
        Optional<LinkedText> text = LinkedText.of(state, width);
        if (text.isEmpty()) {
            return Optional.empty();
        }
        ChosenLink current = state.open().work().link();
        Optional<CommentText.Link> chosen = text.get().chosen(current);
        return switch (command) {
            case NEXT_LINK, PREVIOUS_LINK -> {
                List<CommentText.Link> links = text.get().links();
                if (links.isEmpty()) {
                    yield Optional.of(Effect.NONE);
                }
                int next = nextLink(command, chosen.isPresent() ? current.index() : -1, links.size());
                setLink(new ChosenLink(text.get().place(), next));
                yield Optional.of(scrollTo.apply(inSight(links.get(next).row(), scroll, visible)));
            }
            case OPEN -> chosen.map(link -> openLink(link).orElse(Effect.NONE));
            case OPEN_BROWSER -> chosen.map(link -> browse(link.target()));
            case CLOSE_OVERLAY -> chosen.map(link -> setLink(ChosenLink.NONE));
            case LINKED ->
                Optional.of(openTextLinks(
                        TextLinks.of(
                                text.get().place(),
                                TextLinks.name(state),
                                text.get().links(),
                                state.open().repo(),
                                Optional.empty(),
                                List.of()),
                        state.open().repo()));
            default -> Optional.empty();
        };
    }

    /** The link ] or [ goes to from the one at {@code at}, or -1 for none: past the last one, the first. */
    static int nextLink(Command command, int at, int count) {
        boolean back = command == Command.PREVIOUS_LINK;
        return Math.floorMod(at < 0 && back ? -1 : at + (back ? -1 : 1), count);
    }

    /** The scroll that shows {@code row} among {@code visible} rows, {@code scroll} itself when it already does. */
    static int inSight(int row, int scroll, int visible) {
        return Math.max(0, row < scroll ? row : row >= scroll + visible ? row - visible + 1 : scroll);
    }

    /**
     * The key J on a text with links: its one issue or pull request of {@code repo}, its own repository, opens at once, as on a pull
     * request's screen; otherwise the list opens, with a note when the text links to none, and GitHub is asked what the
     * first ones are.
     */
    private Effect openTextLinks(TextLinks list, RepoRef repo) {
        if (list.rows().size() == 1
                && (state.reader().isPresent()
                        || list.rows().getFirst().reference() == null
                        || list.rows().getFirst().reference().repo().equals(repo))) {
            return openTextLink(list.rows().getFirst());
        }
        return askTextLinks(list);
    }

    /**
     * The list of a text's links: the arrows choose, Enter opens the item here, o on GitHub (O copies its link), and Esc
     * closes the list onto the text as it was.
     */
    private Effect textLinksCommand(TextLinks list, Command command, int pageRows) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> askTextLinks(list.moved(-1));
            case MOVE_DOWN -> askTextLinks(list.moved(1));
            case PAGE_UP -> askTextLinks(list.moved(-pageRows));
            case PAGE_DOWN -> askTextLinks(list.moved(pageRows));
            case HOME -> askTextLinks(list.moved(-FAR));
            case END -> askTextLinks(list.moved(FAR));
            case OPEN -> list.chosen().map(this::openTextLink).orElseGet(() -> setTextLinks(Optional.empty()));
            case OPEN_BROWSER ->
                list.chosen().<Effect>map(row -> new Effect.OpenUrl(row.link())).orElse(Effect.NONE);
            case CLOSE_OVERLAY, LINKED -> setTextLinks(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /** The list as it now is, with GitHub asked about the next references once the cursor nears them. */
    private Effect askTextLinks(TextLinks list) {
        List<ItemRef> wanted = list.wanted();
        if (wanted.isEmpty()) {
            return setTextLinks(Optional.of(list));
        }
        long id = nextId();
        setTextLinks(Optional.of(list.asking(id, wanted)));
        return new Effect.ResolveMentions(id, wanted);
    }

    /**
     * Opens an item of the list in place of the text, as Enter on its link does: Esc then comes back to the text, not to
     * the list. An item GitHub has not said the kind of is asked first, as a link is.
     */
    private Effect openTextLink(TextLinks.Row row) {
        if (row.destination().isPresent()) {
            setTextLinks(Optional.empty());
            if (row.destination().get().direct())
                return directJump(row.url(), row.destination().get());
            if (agents.state().popup().orElse(null) instanceof AgentPopup.Showing)
                return agents.openDiscussionFromConversation(row.destination().get());
            return jump(row.destination().get());
        }
        if (row.person()) {
            setTextLinks(Optional.empty());
            return openPerson(row.url());
        }
        if (agents.state().popup().orElse(null) instanceof AgentPopup.Showing showing) {
            if (showing.links().list().isPresent()) {
                setTextLinks(Optional.empty());
            }
            return row.item()
                    .map(item -> agents.openFromConversation(row.reference(), item.kind()))
                    .orElseGet(() -> agents.askInConversation(row.reference()));
        }
        Optional<DetailScreen> shown = state.open().work().detail();
        boolean waits = shown.map(detail ->
                        detail.proposed().isPresent() || detail.running().isPresent())
                .orElseGet(this::movedOnFromReference);
        setTextLinks(Optional.empty());
        if (waits) {
            referenceNote(Note.refused(WAIT));
            return Effect.NONE;
        }
        if (row.item().isEmpty()) {
            return openReference(row.reference());
        }
        ItemRef target = row.reference();
        WorkItem.Kind kind = row.item().get().kind();
        if (kind == WorkItem.Kind.DISCUSSION) return jump(new TextLinks.Destination(target.repo(), target.number()));
        setReader(Optional.empty());
        return shown.isPresent()
                ? openItem(target.repo(), kind, target.number())
                : openOverPage(target.repo(), kind, target.number());
    }

    /** The list over the text the keys go to: the agent's conversation covers the repository's texts. */
    private Effect setTextLinks(Optional<TextLinks> value) {
        if (agents.state().popup().orElse(null) instanceof AgentPopup.Showing showing) {
            agents.setAgentPopup(showing.withLinks(showing.links().withList(value)));
            return Effect.NONE;
        }
        return setRepoTextLinks(value);
    }

    private Effect setRepoTextLinks(Optional<TextLinks> value) {
        setOpen(state.open().withWork(state.open().work().withTextLinks(value)));
        return Effect.NONE;
    }

    private Effect setLink(ChosenLink value) {
        setOpen(state.open().withWork(state.open().work().withLink(value)));
        return Effect.NONE;
    }

    private Effect setReadme(UnaryOperator<ReadmeTile> change) {
        RepoWork work = state.open().work();
        setOpen(state.open().withWork(work.withReadme(change.apply(work.readme()))));
        return Effect.NONE;
    }

    /**
     * Whether the keys go to the README tile: R moved the focus there, on an overview wide enough to show it, with
     * nothing proposed or filtered.
     */
    private boolean readmeFocused() {
        return state.screen() == Screen.REPOSITORY
                && onOverview()
                && state.open().proposed().isEmpty()
                && !filtering()
                && state.open().work().readme().focused()
                && width >= AppView.WIDE;
    }

    /**
     * The README tile with the focus: the arrows, the page keys, Home and End scroll it, Enter reads it whole, and Esc
     * or R gives the keys back to the files. Any other key does what it does on the overview.
     */
    private Optional<Effect> readmeCommand(Command command) {
        Optional<Effect> linked = linkCommand(
                command,
                AppView.readmeRows(state.open(), width, height),
                state.open().work().readme().scroll(),
                row -> setReadme(readme -> readme.scrolled(row - readme.scroll(), readmeLast())));
        if (linked.isPresent()) {
            return linked;
        }
        int page = Math.max(1, AppView.readmeRows(state.open(), width, height) - 1);
        OptionalInt step = scrollStep(command, page);
        if (step.isPresent()) {
            return Optional.of(setReadme(readme -> readme.scrolled(step.getAsInt(), readmeLast())));
        }
        return switch (command) {
            case OPEN -> Optional.of(openReadme());
            case CLOSE_OVERLAY, REPLY -> Optional.of(setReadme(readme -> readme.withFocus(false)));
            default -> Optional.empty();
        };
    }

    /**
     * The key R on the overview: the focus moves to the README tile when it is on screen and holds a README, otherwise
     * the whole README opens in the file viewer.
     */
    private Effect readmeKey() {
        ReadmeTile tile = state.open().work().readme();
        if (width >= AppView.WIDE
                && tile.readme().isPresent()
                && state.open().proposed().isEmpty()) {
            return setReadme(readme -> readme.withFocus(true));
        }
        return openReadme();
    }

    private Effect command(Command command, int pageRows) {
        if (command == Command.EXIT) {
            return Effect.QUIT;
        }
        // Q asks for reviewers on a pull request, and quits as q everywhere else
        if (command == Command.REVIEWERS && !reviewersKey()) {
            command = Command.QUIT;
        }
        // E lists the remotes on the overview of a clone, and is e everywhere else
        if (command == Command.REMOTES && !(remotesKey())) {
            command = Command.EDIT_TITLE;
        }
        if (state.quitAsked()) {
            return quitCommand(command);
        }
        // O copies the link o would open: every screen answers o, so O follows it rather than each screen answering
        // twice
        if (command == Command.COPY_LINK) {
            return dispatch(Command.OPEN_BROWSER, pageRows) instanceof Effect.OpenUrl open
                    ? copyLink(open.url())
                    : Effect.NONE;
        }
        Effect effect = dispatch(command, pageRows);
        // Every screen answers q with Quit: ask here once rather than in each of them
        if (effect instanceof Effect.Quit) {
            state = state.withQuitAsked(true);
            return Effect.NONE;
        }
        return effect;
    }

    /** The doctor popup: it scrolls, reads again on r, copies its report on y, and Esc or ! closes it. */
    private Effect doctorCommand(Doctor doctor, Command command, int pageRows) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case CLOSE_OVERLAY, DOCTOR -> {
                state = state.withDoctor(Optional.empty());
                yield Effect.NONE;
            }
            case REFRESH, REPLY -> {
                if (doctor.reading()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                state = state.withDoctor(Optional.of(doctor.rereading(id)));
                yield new Effect.Diagnose(id, true);
            }
            case COPY_SHA ->
                doctor.diagnosis().isEmpty()
                        ? Effect.NONE
                        : new Effect.Copy(DoctorText.report(doctorRows(doctor)), "the doctor report");
            case MOVE_UP -> scrollDoctor(doctor, -1);
            case MOVE_DOWN -> scrollDoctor(doctor, 1);
            case PAGE_UP -> scrollDoctor(doctor, -pageRows);
            case PAGE_DOWN -> scrollDoctor(doctor, pageRows);
            case HOME -> scrollDoctor(doctor, -FAR);
            case END -> scrollDoctor(doctor, FAR);
            default -> Effect.NONE;
        };
    }

    private List<DoctorText.Row> doctorRows(Doctor doctor) {
        return DoctorText.rows(doctor, width, height, now());
    }

    private Effect scrollDoctor(Doctor doctor, int delta) {
        int last = Math.max(0, doctorRows(doctor).size() - AppView.doctorRows(height));
        state = state.withDoctor(Optional.of(doctor.scrolled(Math.min(Math.max(doctor.scroll() + delta, 0), last))));
        return Effect.NONE;
    }

    /** The doctor's answer, kept only while the popup that asked for it is open. */
    public void onDiagnosis(long requestId, Diagnosis diagnosis) {
        state.doctor()
                .filter(doctor -> doctor.requestId() == requestId)
                .ifPresent(doctor -> state = state.withDoctor(Optional.of(doctor.answered(diagnosis))));
    }

    /** The quit confirmation: Enter or q again quits, Esc goes back to the screen, every other key is ignored. */
    private Effect quitCommand(Command command) {
        return switch (command) {
            case QUIT, OPEN -> Effect.QUIT;
            case CLOSE_OVERLAY -> {
                state = state.withQuitAsked(false);
                yield Effect.NONE;
            }
            default -> Effect.NONE;
        };
    }

    private Effect dispatch(Command command, int pageRows) {
        // The doctor covers everything, even the help: it takes the keys while it is open, and opens from anywhere
        if (state.doctor().isPresent()) {
            return doctorCommand(state.doctor().get(), command, pageRows);
        }
        if (command == Command.DOCTOR) {
            long id = nextId();
            state = state.withDoctor(Optional.of(Doctor.opening(id)));
            return new Effect.Diagnose(id, false);
        }
        // The agent popup opens over any screen and takes every key but the doctor's
        if (agents.state().popup().isPresent()) {
            Optional<Effect> search = textSearchCommand(command);
            if (search.isPresent()) return search.get();
            return agents.agentCommand(agents.state().popup().get(), command, pageRows);
        }
        if (command == Command.AGENT && !state.helpVisible()) {
            return agents.openAgent();
        }
        // ; opens the agents screen from any screen, over a popup of the repository too, which Esc comes back to
        if (command == Command.SHOW_AGENTS) {
            return agents.agentsReachable() ? agents.showAgents(Optional.empty()) : Effect.NONE;
        }
        // The help hides every dialog: a key must not propose or confirm what the user cannot see
        if (state.helpVisible()) {
            return helpCommand(command, pageRows);
        }
        if (state.repoAction().isPresent()) {
            return repoActionCommand(state.repoAction().get(), command);
        }
        if (state.upstream().isPresent()) {
            return upstreamCommand(command);
        }
        if (state.sortMenu().isPresent()) {
            return sortMenuCommand(command);
        }
        if (state.discussionPopup().orElse(null) instanceof PullPopup.Title title)
            return command == Command.SAVE || command == Command.OPEN
                    ? discussions.title(title)
                    : titleCommand(title, command);
        if (state.discussionPopup().orElse(null) instanceof PullPopup.Lock lock)
            return command == Command.OPEN ? discussions.lock(lock) : lockCommand(lock, command);
        if (state.discussionPopup().orElse(null) instanceof PullPopup.Labels labels) {
            if (command == Command.DELETE || command == Command.START_FILTER) return Effect.NONE;
            return command == Command.OPEN ? discussions.applyLabels(labels) : labelsCommand(labels, command);
        }
        if (state.discussionPopup().orElse(null) instanceof PullPopup.Body body) return bodyCommand(body, command);
        if (state.discussionPopup().orElse(null) instanceof PullPopup.Moderate menu)
            return moderateCommand(menu, command);
        if (state.discussionPopup().orElse(null) instanceof PullPopup.Compose compose)
            return composeCommand(compose, command);
        if (discussions
                .shownDiscussion()
                .filter(screen -> screen.edit().active())
                .isPresent())
            return discussions.editCommand(discussions.shownDiscussion().get(), command);
        // The list J opened over a text takes the keys before the comment popup, the page and the README under it
        Optional<TextLinks> textLinks = TextLinks.shown(state, width);
        if (textLinks.isPresent()) {
            return textLinksCommand(textLinks.get(), command, pageRows);
        }
        Optional<Effect> searched = textSearchCommand(command);
        if (searched.isPresent()) {
            return searched.get();
        }
        if (state.reader().isPresent()) {
            if (command == Command.EDIT_TITLE
                    && discussions
                            .shownDiscussion()
                            .flatMap(DiscussionScreen::editable)
                            .isPresent()) {
                var body = discussions
                        .shownDiscussion()
                        .flatMap(DiscussionScreen::editable)
                        .orElseThrow();
                setReader(Optional.empty());
                return discussions.popup(Optional.of(body));
            }
            if (command == Command.REACT
                    && discussions
                            .shownDiscussion()
                            .filter(screen -> screen.actionable()
                                    .filter(entry -> entry.permissions().react())
                                    .isPresent())
                            .isPresent()) {
                setReader(Optional.empty());
                return discussions.react(discussions.shownDiscussion().get());
            }
            return readerCommand(command);
        }
        if (pullOpen()
                && state.open().work().detail().orElse(null) instanceof PullScreen current
                && current.proposed().orElse(null) == PullOperation.COMMENT
                && current.popup().orElse(null) instanceof PullPopup.Compose draft
                && draft.followUp()) {
            int visible = AppView.followUpRows(height);
            OptionalInt step = scrollStep(command, visible);
            if (step.isPresent()) {
                int size = AppView.followUpLines(draft.edit().text().stripTrailing(), width)
                        .size();
                int next =
                        Clamp.to(draft.followUpScroll().orElseThrow() + step.getAsInt(), Math.max(0, size - visible));
                return setPopup(draft.scrolledTo(next));
            }
        }
        if (state.detailPopup().isPresent()) {
            return popupCommand(state.detailPopup().get(), command);
        }
        if (state.repoPopup().isPresent()) {
            return repoPopupCommand(state.repoPopup().get(), command);
        }
        if (state.bulkLabels().isPresent()) {
            return bulkLabelsCommand(state.bulkLabels().get(), command);
        }
        if (state.screen() == Screen.INBOX) {
            return inboxCommand(command, pageRows);
        }
        if (state.screen() == Screen.AGENTS) {
            return agentsCommand(command, pageRows);
        }
        if (state.agentsTab().isPresent()) {
            Optional<Effect> taken = agents.agentsCommand(command, pageRows);
            if (taken.isPresent()) {
                return taken.get();
            }
            if (!leftToRepository(command)) {
                return Effect.NONE;
            }
        }
        if (state.screen() == Screen.FEED && state.feed().choosing().isPresent()) {
            return sourceChooserCommand(command, pageRows);
        }
        if (state.choosingContext()) {
            return contextCommand(command);
        }
        if (state.screen() == Screen.SEARCH) return searchCommand(command, pageRows);
        if (state.screen() == Screen.FEED) {
            return feedCommand(command, pageRows);
        }
        if (readmeFocused()) {
            Optional<Effect> handled = readmeCommand(command);
            if (handled.isPresent()) {
                return handled.get();
            }
        }
        Optional<DiscussionScreen> discussion = discussions.shownDiscussion();
        if (discussion.isPresent()) {
            if (command == Command.CLOSE_OVERLAY
                    && state.open().work().conversation().isPresent()) {
                return agents.backToConversation(
                        state.open().work().conversation().get());
            }
            if (command == Command.CLOSE_OVERLAY
                    && discussion.get().row().isEmpty()
                    && state.open().work().returnRepo().isEmpty()) {
                setOpen(state.open().withWork(state.open().work().withDiscussion(Optional.empty())));
                return state.home() == Screen.INBOX ? showInbox() : showFeed();
            }
            if (command == Command.CLOSE_OVERLAY
                    && discussion.get().row().isEmpty()
                    && state.open().work().returnRepo().isPresent()) {
                setOpen(state.open().work().returnRepo().get());
                return reloadRepo();
            }
            if (command == Command.LINKED) {
                return discussion
                        .get()
                        .selected()
                        .filter(entry -> !entry.deleted())
                        .map(entry -> discussionLinks(CommentText.links(CommentText.layout(
                                entry.comment().body(),
                                AppView.readerTextWidth(width),
                                state.open().textLinks()))))
                        .orElse(Effect.NONE);
            }
            if (command == Command.AUTHOR) {
                return discussion
                        .get()
                        .selected()
                        .map(entry -> openAuthor(entry.comment().author()))
                        .orElse(Effect.NONE);
            }
            Optional<Effect> handled = discussions.discussionCommand(discussion.get(), command, pageRows);
            if (handled.isPresent()) {
                return handled.get();
            }
        }
        if (discussions.onTab()) {
            Optional<Effect> handled = discussions.command(command);
            if (handled.isPresent()) {
                return handled.get();
            }
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case REFRESH -> refresh();
            case SHOW_DASHBOARD -> showDashboard();
            case SHOW_INBOX -> showInbox();
            case TAB_OVERVIEW -> selectTab(Section.OVERVIEW);
            case TAB_PULLS -> selectTab(Section.PULLS);
            case TAB_ISSUES -> selectTab(Section.ISSUES);
            case TAB_ACTIONS -> selectTab(Section.ACTIONS);
            case TAB_RELEASES -> selectTab(Section.RELEASES);
            case TAB_DISCUSSIONS -> selectTab(Section.DISCUSSIONS);
            case NEXT_TAB -> cycleTab(true);
            case PREVIOUS_TAB -> cycleTab(false);
            // The texts whose links ] and [ choose take them before; on a pull request they move along its stack
            case NEXT_LINK, PREVIOUS_LINK ->
                popupAllowed() && pullOpen()
                        ? moveInStack(command == Command.NEXT_LINK ? StackRead.Move.ABOVE : StackRead.Move.BELOW)
                        : Effect.NONE;
            case TOGGLE_HELP -> {
                state = state.withHelp(KeyHelp.opened());
                yield Effect.NONE;
            }
            case CLOSE_OVERLAY -> closeOverlay();
            case MOVE_UP -> move(-1);
            case MOVE_DOWN -> move(1);
            case PAGE_UP -> page(-1, pageRows);
            case PAGE_DOWN -> page(1, pageRows);
            case HOME -> move(-FAR);
            case END -> move(FAR);
            case OPEN -> open();
            case UPDATE, UPDATE_DEFAULT -> {
                if (state.screen() == Screen.DASHBOARD) {
                    yield proposeAssignment(PullOperation.UNASSIGN);
                }
                if (repoPullList() || repoIssueList()) {
                    yield proposeRepoAssignment(PullOperation.UNASSIGN);
                }
                if (detailOpen()) {
                    yield proposeDetail(PullOperation.UNASSIGN);
                }
                yield command == Command.UPDATE_DEFAULT ? proposeUpdateDefault() : proposeUpdate();
            }
            // * unstars a repository the user starred, and stars any other; in the list, the marked ones
            case STAR ->
                state.screen() == Screen.PICKER
                        ? proposeList(ListPlan.Key.STAR)
                        : state.screen() == Screen.REPOSITORY
                                ? repositoryCommand(RepoPlan.starOffer(state.open())
                                        .map(RepoPlan.Offer::operation)
                                        .orElse(RepoOperation.STAR))
                                : Effect.NONE;
            case SYNC_FORK ->
                state.screen() == Screen.PICKER
                        ? proposeList(ListPlan.Key.SYNC)
                        : popupAllowed() && pullOpen()
                                ? proposePull(PullOperation.CHECK_OUT)
                                : repositoryCommand(RepoOperation.SYNC_FORK);
            // w resets the clone on the overview, picks a workflow on the actions tab and writes a review on a pull
            // request
            case RESET -> {
                if (onOverview()) {
                    yield repositoryCommand(RepoOperation.RESET);
                }
                if (onActions()) {
                    yield openWorkflows();
                }
                yield popupAllowed() && pullOpen() ? openReview(Optional.empty()) : Effect.NONE;
            }
            case APPROVE -> {
                if (state.screen() == Screen.PICKER) {
                    yield proposeList(ListPlan.Key.ARCHIVE);
                }
                if (state.screen() == Screen.DASHBOARD) {
                    yield proposeBulk(PullOperation.APPROVE);
                }
                if (onActions()) {
                    yield openRunApproval();
                }
                yield repoPullList() ? proposeRepoBulk(PullOperation.APPROVE) : proposePull(PullOperation.APPROVE);
            }
            case WITHDRAW_REVIEW -> {
                if (state.screen() == Screen.DASHBOARD) {
                    yield proposeWithdrawReview();
                }
                if (repoPullList()) {
                    yield proposeRepoBulk(PullOperation.WITHDRAW_REVIEW);
                }
                // A on the overview shows the repository's activity
                if (onOverview() && !state.helpVisible()) {
                    yield showActivity();
                }
                yield state.open().work().pull().isPresent() ? proposePull(PullOperation.WITHDRAW_REVIEW) : Effect.NONE;
            }
            case MERGE ->
                state.screen() == Screen.DASHBOARD
                        ? proposeBulk(PullOperation.MERGE)
                        : repoPullList() ? proposeRepoBulk(PullOperation.MERGE) : proposeMerge();
            case MARK -> onOverview() ? markFile() : toggleMark();
            case FORK -> {
                if (state.screen() == Screen.PICKER) {
                    yield pickedRepository()
                            .map(entry -> proposeFork(entry.repo()))
                            .orElse(Effect.NONE);
                }
                if (onOverview()
                        && RepoPlan.forkable(state.open(), state.picker().login())) {
                    yield state.helpVisible() ? Effect.NONE : proposeOpenFork();
                }
                if (repoIssueList()) {
                    yield openNewIssue();
                }
                if (issueOpen()) {
                    yield popupAllowed() ? openNewSubIssue() : Effect.NONE;
                }
                yield onOverview() || repoPullList() ? openNewPull() : Effect.NONE;
            }
            case CLOSE -> {
                if (switchCloseReason()) {
                    yield Effect.NONE;
                }
                if (state.screen() == Screen.PICKER) {
                    yield proposeList(ListPlan.Key.DELETE);
                }
                if (state.screen() == Screen.DASHBOARD) {
                    yield proposeClose();
                }
                // x on the actions tab cancels the run under the cursor
                if (onActions()) {
                    yield proposeCancelRun();
                }
                if (repoPullList() || repoIssueList()) {
                    yield proposeRepoClose();
                }
                if (onOverview()) {
                    yield RepoPlan.cloneGone(state.open()) ? proposeDeleteClone() : proposeDeleteOpenFork();
                }
                yield detailOpen() ? proposeDetail(detailCloseOrReopen()) : Effect.NONE;
            }
            case ASSIGN -> {
                if (state.screen() == Screen.DASHBOARD) {
                    yield proposeAssignment(PullOperation.ASSIGN);
                }
                if (repoPullList() || repoIssueList()) {
                    yield proposeRepoAssignment(PullOperation.ASSIGN);
                }
                if (onOverview() && !state.helpVisible()) {
                    yield openGitDetails();
                }
                yield detailOpen() ? proposeDetail(PullOperation.ASSIGN) : Effect.NONE;
            }
            case OPEN_BROWSER -> openInBrowser();
            // command() answers V and O before any screen sees them
            case COPY_LINK, COPY_SHA, DOCTOR, AGENT, SHOW_AGENTS -> Effect.NONE;
            case UPSTREAM -> upstream();
            // On a repository or the list, F shows its forks; the dashboard has none
            case FORKS -> state.screen() == Screen.DASHBOARD ? showFeed() : forks();
            case START_FILTER -> onFiles() && !state.helpVisible() ? openFinder() : startFilter();
            case COLLAPSE_ALL -> {
                if (onFiles()) {
                    setFiles(state.open().work().files().collapsedAll());
                }
                yield Effect.NONE;
            }
            case TOGGLE_STALE -> toggleStale();
            case MODERATE ->
                detailOpen() ? (popupAllowed() ? openModerate(Optional.empty()) : Effect.NONE) : toggleStale();
            case REACT -> popupAllowed() ? openReactions(Optional.empty()) : Effect.NONE;
            // S sorts a list; a pull request has nothing to sort, and shows its stack instead
            case SORT -> popupAllowed() && pullOpen() ? openStack() : sort();
            case COMPLETE -> complete();
            case BACKSPACE -> backspace();
            case DELETE -> onOverview() ? offerDiscard() : Effect.NONE;
            case SAVE, PREVIEW, SAVED_REPLIES, AGENT_MODEL, MARK_ALL, PASTE -> Effect.NONE;
            case EDIT_TITLE -> popupAllowed() ? openTitleEditor() : onOverview() ? editSelectedFile() : Effect.NONE;
            case EDIT_LABELS -> editLabels();
            case ASSIGNEES -> editAssignees();
            case REVIEWERS -> openReviewers();
            case HISTORY -> onOverview() && !state.helpVisible() ? openHistory() : editLabels();
            case VIEW_DIFF -> {
                if (onReleases() && !state.helpVisible()) {
                    yield chooseReleaseBase();
                }
                yield state.screen() == Screen.PICKER
                        ? proposeList(ListPlan.Key.VISIBILITY)
                        : popupAllowed() && pullOpen() ? openDiff() : onOverview() ? openLocalDiff() : Effect.NONE;
            }
            case LINKED -> popupAllowed() ? openLinked() : openListedSession();
            case AUTHOR -> popupAllowed() ? openSelectedAuthor() : Effect.NONE;
            case RELATIONS -> {
                if (popupAllowed() && (issueOpen() || pullOpen())) {
                    yield openRelations();
                }
                // K on the pull requests tab lists the repository's stacks: a list has no relationships
                yield repoPullList() && !state.helpVisible() ? openStacks() : Effect.NONE;
            }
            case CHECKS -> popupAllowed() && pullOpen() ? openChecks() : onOverview() ? openCommit() : Effect.NONE;
            case PUSH -> {
                if (repoIssueList()) {
                    yield proposeRepoPin();
                }
                if (issueOpen()) {
                    yield proposeIssue(state.open()
                            .work()
                            .issue()
                            .flatMap(IssueScreen::head)
                            .map(IssuePlan::pinToggle)
                            .orElse(PullOperation.PIN));
                }
                yield state.screen() == Screen.REPOSITORY ? proposePush() : showPicker();
            }
            case COPILOT -> {
                if (state.screen() == Screen.DASHBOARD
                        && state.dashboard().bulk().proposed().isEmpty())
                    yield openSelectedRepository(
                            state.dashboard().selected().map(row -> row.item().repo()));
                yield popupAllowed() && pullOpen()
                        ? openCopilot()
                        : onFiles() && !state.helpVisible() ? openSearch() : Effect.NONE;
            }
            case LOCK ->
                popupAllowed() && detailOpen()
                        ? lockOrUnlock()
                        : onOverview() && !state.helpVisible() ? openStashes() : Effect.NONE;
            case WATCH -> {
                if (detailOpen()) {
                    yield popupAllowed() ? subscribeOrUnsubscribe() : Effect.NONE;
                }
                yield state.screen() == Screen.REPOSITORY && !state.helpVisible() ? openWatch() : Effect.NONE;
            }
            // $ lists the security alerts of the repository on any of its tabs; a pull request or an issue has none
            case SECURITY ->
                state.screen() == Screen.REPOSITORY && !detailOpen() && !state.helpVisible()
                        ? this.security.openSecurity(SecurityKind.DEPENDABOT)
                        : Effect.NONE;
            case SETTINGS -> onOverview() && !state.helpVisible() ? openSettings() : Effect.NONE;
            case DRAFT -> draft();
            case TAGS ->
                popupAllowed() && issueOpen()
                        ? openTransfer()
                        : onOverview() && !state.helpVisible() ? openTags(Optional.empty(), Optional.empty()) : draft();
            case BRANCHES ->
                popupAllowed()
                        ? pullOpen() ? branchOfPull() : openLinkBranch()
                        : onOverview() && !state.helpVisible()
                                ? state.open().path().isPresent()
                                        ? openBranches()
                                        : openGitHubBranches(Optional.empty())
                                : Effect.NONE;
            // B is an alias of u on the overview, kept for the hands that learnt it; on a pull request it changes the
            // base
            case PULL_BRANCH ->
                popupAllowed() && pullOpen()
                        ? openBase()
                        : onOverview() && !state.helpVisible() ? proposeUpdate() : Effect.NONE;
            case WORKTREES ->
                popupAllowed() && pullOpen()
                        ? openPullWorktrees()
                        : onOverview() && !state.helpVisible() ? openWorktrees() : Effect.NONE;
            case REMOTES -> onOverview() && !state.helpVisible() ? openRemotes() : Effect.NONE;
            case SHOW_PICKER -> showPicker();
            case FOLD -> fold(true);
            case UNFOLD -> fold(false);
            case REPLY ->
                detailOpen()
                        ? (popupAllowed() ? openReply(Optional.empty()) : Effect.NONE)
                        : onOverview() ? readmeKey() : onActions() ? openRerun() : refresh();
            case CHANGE_SCOPE -> {
                if (detailOpen()) {
                    yield popupAllowed() ? openComposer(PullPopup.Compose.blank()) : Effect.NONE;
                }
                if (repoPullList() || repoIssueList()) {
                    yield toggleClosed();
                }
                if (state.screen() == Screen.REPOSITORY) {
                    yield repositoryCommand(RepoOperation.CLONE);
                }
                if (state.screen() == Screen.DASHBOARD
                        && state.dashboard().bulk().proposed().isEmpty()) {
                    Dashboard dashboard = state.dashboard();
                    Optional<String> shown = contextOptions().stream()
                            .filter(dashboard.context()::shows)
                            .findFirst()
                            .orElseThrow();
                    setDashboard(dashboard.withChooser(Optional.of(new DashboardContext.Chooser(shown, "", ""))));
                }
                if (state.screen() == Screen.PICKER && !state.picker().context().open()) {
                    PickerState picker = state.picker();
                    int index = picker.options().indexOf(picker.scope());
                    setPicker(picker.withContext(new Context(true, Math.max(index, 0), "", "", false)));
                }
                yield Effect.NONE;
            }
            case EXIT -> Effect.QUIT;
            case NONE -> Effect.NONE;
        };
    }

    /** How far the arrows, the page keys, Home and End move a scrolled text; empty for any other key. */
    static OptionalInt scrollStep(Command command, int page) {
        return switch (command) {
            case MOVE_UP -> OptionalInt.of(-1);
            case MOVE_DOWN -> OptionalInt.of(1);
            case PAGE_UP -> OptionalInt.of(-page);
            case PAGE_DOWN -> OptionalInt.of(page);
            case HOME -> OptionalInt.of(-FAR);
            case END -> OptionalInt.of(FAR);
            default -> OptionalInt.empty();
        };
    }

    /**
     * The comment popup takes the keys while it is open: it scrolls, Tab chooses a link, o opens it on GitHub and Enter
     * opens a reference to this repository here, as J does; Enter or Esc closes it otherwise.
     */
    private Effect readerCommand(Command command) {
        AppState.Reader reader = state.reader().orElseThrow();
        int visible = AppView.readerRows(height);
        List<CommentText.Row> rows = CommentText.layout(
                reader.comment().body(),
                AppView.readerTextWidth(width),
                state.open().textLinks());
        int last = rows.size() - visible;
        OptionalInt step = scrollStep(command, Math.max(1, visible - 1));
        if (step.isPresent()) {
            return setReader(Optional.of(reader.scrolled(step.getAsInt(), last)));
        }
        List<CommentText.Link> links = CommentText.links(rows);
        Optional<CommentText.Link> chosen = reader.link() >= 0 && reader.link() < links.size()
                ? Optional.of(links.get(reader.link()))
                : Optional.empty();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case NEXT_TAB, PREVIOUS_TAB, NEXT_LINK, PREVIOUS_LINK -> {
                if (links.isEmpty()) {
                    yield Effect.NONE;
                }
                boolean back = command == Command.PREVIOUS_TAB || command == Command.PREVIOUS_LINK;
                int next = Math.floorMod(chosen.isEmpty() && back ? -1 : reader.link() + (back ? -1 : 1), links.size());
                yield setReader(
                        Optional.of(reader.choosing(next, links.get(next).row(), visible)));
            }
            case OPEN_BROWSER ->
                chosen.<Effect>map(link -> new Effect.OpenUrl(link.target())).orElse(Effect.NONE);
            case OPEN -> chosen.flatMap(this::openLink).orElseGet(() -> setReader(Optional.empty()));
            case CLOSE_OVERLAY -> setReader(Optional.empty());
            // e on the description, or on the user's own comment, edits it: the reader closes, the editor opens on
            // the same text
            case EDIT_TITLE ->
                !popupAllowed()
                        ? Effect.NONE
                        : reader.description() ? openBodyEditor() : openCommentEditor(reader.comment());
            case CHANGE_SCOPE -> popupAllowed() ? openComposer(PullPopup.Compose.blank()) : Effect.NONE;
            case REPLY -> popupAllowed() ? openReply(Optional.of(reader.comment())) : Effect.NONE;
            case MODERATE ->
                !reader.description() && popupAllowed() ? openModerate(Optional.of(reader.comment())) : Effect.NONE;
            case REACT -> popupAllowed() ? openReactions(Optional.of(reader)) : Effect.NONE;
            // The lock is on the whole conversation: offered on the description, as H is on a comment
            case LOCK -> reader.description() && popupAllowed() ? lockOrUnlock() : Effect.NONE;
            case LINKED -> openReaderLinks(reader, links);
            case AUTHOR -> openAuthor(reader.comment().author());
            default -> Effect.NONE;
        };
    }

    /**
     * J in the comment popup: the issues and pull requests of that text alone, without the item on screen, with what the
     * conversation's mentions already say of them, so only the others are asked.
     */
    private Effect discussionLinks(List<CommentText.Link> links) {
        OpenRepo open = state.open();
        DiscussionScreen screen = open.work().discussion().orElseThrow();
        return openTextLinks(TextLinks.discussion(screen, links, open.repo()), open.repo());
    }

    private Effect openReaderLinks(AppState.Reader reader, List<CommentText.Link> links) {
        Optional<DetailScreen> detail = state.open().work().detail();
        if (detail.isEmpty()) {
            return discussions.shownDiscussion().isPresent() ? discussionLinks(links) : Effect.NONE;
        }
        RepoRef repo = state.open().repo();
        List<Linked> known = new ArrayList<>(detail.get().mentions().items().orElse(List.of()));
        detail.get().reachable().ifPresent(known::addAll);
        return openTextLinks(
                TextLinks.of(
                        TextLinks.readerPlace(repo, detail.get().number(), reader),
                        TextLinks.name(state),
                        links,
                        repo,
                        Optional.of(new ItemRef(repo, detail.get().number())),
                        known),
                repo);
    }

    private Effect toggleStale() {
        if (onActions()) {
            return Effect.NONE;
        }
        focusedFilter().ifPresent(filter -> setFocusedFilter(filter.toggledStale()));
        return Effect.NONE;
    }

    /**
     * The key H: the comment popup for {@code comment}, or for the row under the cursor, with what GitHub lets the user
     * do with it. The description is not a comment: it is edited with e.
     */
    private Effect openModerate(Optional<Comment> comment) {
        Optional<DetailScreen> detail = state.open().work().detail();
        if (detail.isEmpty()) {
            return Effect.NONE;
        }
        if (detailBusy(state.open())) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        List<Comment> rows = detail.get().conversation();
        int row = detail.get().clampedCursor();
        if (comment.isEmpty() && (rows.isEmpty() || detail.get().isDescription(row))) {
            updateDetail(current -> current.withNote(
                    Optional.of(Note.refused("Choose a comment first: the description is edited with e"))));
            return Effect.NONE;
        }
        Comment target = comment.orElseGet(() -> rows.get(row));
        Optional<String> refusal = target.identified()
                ? Optional.<String>empty()
                : target.nodeId().isBlank()
                        ? Optional.of("GitHub gave no id for this comment: refresh with r")
                        : Optional.of("A review's text is not hidden or deleted as a comment: do it on GitHub");
        Optional<PullPopup.Moderate> popup = refusal.isPresent() ? Optional.empty() : PullPopup.Moderate.of(target);
        setReader(Optional.empty());
        if (popup.isEmpty()) {
            String reason = refusal.orElse("You cannot hide or delete " + target.author() + "'s comment");
            updateDetail(current -> current.withNote(Optional.of(Note.refused(reason))));
            return Effect.NONE;
        }
        updateDetail(current -> current.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(popup.get())));
        return Effect.NONE;
    }

    /** Enter on a row proposes it: the popup waits behind the confirmation, and Esc there comes back to it. */
    private Effect moderateCommand(PullPopup.Moderate moderate, Command command) {
        if (command == Command.OPEN && state.discussionPopup().isPresent())
            return discussions.moderate(moderate.chosen().orElseThrow());
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(moderate.moved(-1));
            case MOVE_DOWN -> setPopup(moderate.moved(1));
            case HOME -> setPopup(moderate.moved(-FAR));
            case END -> setPopup(moderate.moved(FAR));
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case OPEN ->
                moderate.chosen()
                        .map(choice -> proposeDetail(choice.operation()))
                        .orElseGet(() -> setPopup(Optional.empty()));
            default -> Effect.NONE;
        };
    }

    /**
     * The key +: the reaction popup for the comment or description in {@code reader}, or for the row under the cursor.
     * The reactions are read from GitHub as it opens, so the user's own are ticked.
     */
    private Effect openReactions(Optional<AppState.Reader> reader) {
        Optional<DetailScreen> detail = state.open().work().detail();
        if (detail.isEmpty()) {
            return Effect.NONE;
        }
        if (detailBusy(state.open())) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        List<Comment> rows = detail.get().conversation();
        if (reader.isEmpty() && rows.isEmpty()) {
            String what = issueOpen() ? "the issue" : "the pull request";
            updateDetail(current -> current.withNote(Optional.of(Note.refused("Still loading " + what))));
            return Effect.NONE;
        }
        int row = detail.get().clampedCursor();
        Comment target = reader.map(AppState.Reader::comment).orElseGet(() -> rows.get(row));
        boolean description = reader.map(AppState.Reader::description)
                .orElseGet(() -> detail.get().isDescription(row));
        if (!description && target.nodeId().isBlank()) {
            updateDetail(current ->
                    current.withNote(Optional.of(Note.refused("GitHub gave no id for this comment: refresh with r"))));
            return Effect.NONE;
        }
        long id = nextId();
        setReader(Optional.empty());
        updateDetail(current -> current.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(PullPopup.React.loading(id, target, description))));
        return new Effect.LoadReactions(
                id,
                state.open().repo(),
                detail.get().number(),
                description ? Optional.empty() : Optional.of(target.nodeId()));
    }

    /**
     * Space ticks the reaction under the cursor; Enter proposes what changed, or the reaction under the cursor when
     * nothing did, so Enter twice adds one reaction. The popup waits behind the confirmation.
     */
    private Effect reactCommand(PullPopup.React react, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(react.moved(-1));
            case MOVE_DOWN -> setPopup(react.moved(1));
            case HOME -> setPopup(react.moved(-FAR));
            case END -> setPopup(react.moved(FAR));
            case MARK -> setPopup(react.toggled());
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case OPEN -> {
                if (!react.ready()) {
                    yield setPopup(Optional.empty());
                }
                PullPopup.React chosen = react.change().isPresent() ? react : react.toggled();
                setPopup(chosen);
                yield finishEdit(chosen.change(), PullOperation.REACT, "Your reactions are unchanged");
            }
            default -> Effect.NONE;
        };
    }

    /** The reactions GitHub has, for the reaction popup that asked for them. */
    public void onReactions(long requestId, Reactions reactions) {
        updateReactions(requestId, popup -> popup.withReactions(reactions));
    }

    public void onReactionsFailure(long requestId, String message) {
        updateReactions(requestId, popup -> popup.withFailure("Cannot read the reactions: " + message));
    }

    private void updateReactions(long requestId, UnaryOperator<PullPopup.React> change) {
        if (state.open() == null) {
            return;
        }
        state.open()
                .work()
                .detail()
                .flatMap(DetailScreen::popup)
                .filter(PullPopup.React.class::isInstance)
                .map(PullPopup.React.class::cast)
                .filter(popup -> popup.requestId() == requestId)
                .ifPresent(popup -> updateDetail(detail -> detail.withPopup(Optional.of(change.apply(popup)))));
    }

    /**
     * The key g: the Copilot popup, with how often Copilot has reviewed the pull request. It waits for the reviews, so it
     * never says Copilot has not reviewed when the reviews are not read yet.
     */
    private Effect openCopilot() {
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (detailBusy(state.open())) {
            updatePull(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        Optional<String> refusal = PullPlan.refusal(pull.detail(), PullOperation.COPILOT_REVIEW);
        if (refusal.isEmpty() && pull.reviews().isEmpty()) {
            refusal = Optional.of(
                    pull.failure(PullScreen.Part.REVIEWS).isPresent()
                            ? "The reviews could not be read: press r, then g again"
                            : "Still loading the reviews");
        }
        if (refusal.isPresent()) {
            String reason = refusal.get();
            updatePull(current -> current.withNote(Optional.of(Note.refused(reason))));
            return Effect.NONE;
        }
        List<Review> copilot = PullPlan.copilotReviews(pull.detail().orElseThrow());
        Optional<Instant> last = copilot.stream().map(Review::submittedAt).max(Comparator.naturalOrder());
        setReader(Optional.empty());
        updatePull(current -> current.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(PullPopup.Copilot.of(copilot.size(), last))));
        return Effect.NONE;
    }

    /**
     * The key b on a pull request: on a merged one, the proposal to delete its branch; on any other, the update popup.
     */
    private Effect branchOfPull() {
        return state.open()
                        .work()
                        .pull()
                        .flatMap(PullScreen::head)
                        .filter(head -> head.state() == WorkItem.State.MERGED)
                        .isPresent()
                ? proposePull(PullOperation.DELETE_BRANCH)
                : openUpdate();
    }

    /** The update popup, to bring the base branch into the pull request's branch. */
    private Effect openUpdate() {
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (detailBusy(state.open())) {
            updatePull(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        Optional<String> refusal = PullPlan.refusal(pull.detail(), PullOperation.UPDATE_BRANCH);
        if (refusal.isPresent()) {
            String reason = refusal.get();
            updatePull(current -> current.withNote(Optional.of(Note.refused(reason))));
            return Effect.NONE;
        }
        setReader(Optional.empty());
        updatePull(current -> current.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(PullPopup.Update.of())));
        return Effect.NONE;
    }

    /**
     * The key B on a pull request: the base popup, over the branches of its repository read from GitHub, to move it onto
     * another base. Refused at once where GitHub would refuse it: a closed or merged pull request, or one in a stack.
     */
    private Effect openBase() {
        OpenRepo open = state.open();
        PullScreen pull = open.work().pull().orElseThrow();
        if (detailBusy(open)) {
            updatePull(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        // The line comments kept for a review sit on the lines of the diff against the base they were written on
        Optional<String> refusal = PullPlan.refusal(pull.detail(), PullOperation.CHANGE_BASE)
                .or(() -> pull.pending().isEmpty()
                        ? Optional.empty()
                        : Optional.of("Send your review with w, or drop its line comments, before changing the base:"
                                + " they are on the diff against the current one"));
        if (refusal.isPresent()) {
            String reason = refusal.get();
            updatePull(current -> current.withNote(Optional.of(Note.refused(reason))));
            return Effect.NONE;
        }
        PullRequest head = pull.detail().orElseThrow().pull();
        // The default branch is listed first among many, and each branch is compared with it
        String defaultBranch = RepoPlan.defaultBranch(open).orElse(head.base());
        long id = nextId();
        setReader(Optional.empty());
        updatePull(current -> current.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(PullPopup.Base.loading(id, head.base(), defaultBranch))));
        return new Effect.LoadGitHubBranches(id, open.repo(), defaultBranch);
    }

    /**
     * The base popup: typing filters, Enter proposes the branch under the cursor (or the name typed) as the new base and
     * the popup waits behind the confirmation, Esc clears the filter, then closes.
     */
    private Effect baseCommand(PullPopup.Base base, Command command) {
        int page = Math.max(1, AppView.readerRows(height) - 2);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(base.moved(-1));
            case MOVE_DOWN -> setPopup(base.moved(1));
            case PAGE_UP -> setPopup(base.moved(-page));
            case PAGE_DOWN -> setPopup(base.moved(page));
            case HOME -> setPopup(base.moved(-FAR));
            case END -> setPopup(base.moved(FAR));
            case BACKSPACE ->
                base.filter().isEmpty() ? Effect.NONE : setPopup(base.withFilter(erasedFrom(base.filter())));
            case CLOSE_OVERLAY -> base.filter().isEmpty() ? setPopup(Optional.empty()) : setPopup(base.withFilter(""));
            case OPEN -> proposeBase(base);
            default -> Effect.NONE;
        };
    }

    /** Enter in the base popup: nothing to propose onto the base it has, nor onto its own head branch. */
    private Effect proposeBase(PullPopup.Base base) {
        Optional<String> chosen = base.chosen();
        if (chosen.isEmpty()) {
            return Effect.NONE;
        }
        PullScreen pull = state.open().work().pull().orElseThrow();
        Optional<String> refusal = pull.head().flatMap(head -> PullPlan.baseRefusal(head, chosen.get()));
        if (refusal.isPresent()) {
            String reason = refusal.get();
            updatePull(current -> current.withNote(Optional.of(Note.refused(reason))));
            return Effect.NONE;
        }
        updatePull(current -> current.withNote(Optional.empty()));
        return proposePull(PullOperation.CHANGE_BASE);
    }

    /**
     * The key z on a pull request or an issue: a locked conversation is proposed for unlocking, any other opens the lock
     * popup, to choose a reason.
     */
    private Effect lockOrUnlock() {
        DetailScreen detail = state.open().work().detail().orElseThrow();
        if (detailBusy(state.open())) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        Optional<Lock> lock = detail.lock();
        if (lock.isEmpty()) {
            String what = issueOpen() ? "the issue" : "the pull request";
            updateDetail(current -> current.withNote(Optional.of(Note.refused("Still loading " + what))));
            return Effect.NONE;
        }
        setReader(Optional.empty());
        if (lock.get().locked()) {
            return proposeDetail(PullOperation.UNLOCK);
        }
        updateDetail(current -> current.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(PullPopup.Lock.of())));
        return Effect.NONE;
    }

    /**
     * The key W on a pull request or an issue: proposes to unsubscribe from a thread the user is subscribed to, and to
     * subscribe to any other. The refusal says when GitHub has not said which applies.
     */
    private Effect subscribeOrUnsubscribe() {
        DetailScreen detail = state.open().work().detail().orElseThrow();
        return proposeDetail(
                detail.subscription().map(PullPlan::subscriptionToggle).orElse(PullOperation.SUBSCRIBE));
    }

    /** Enter on a reason proposes the lock: the popup waits behind the confirmation, and Esc there comes back to it. */
    private Effect lockCommand(PullPopup.Lock lock, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(lock.moved(-1));
            case MOVE_DOWN -> setPopup(lock.moved(1));
            case HOME -> setPopup(lock.moved(-FAR));
            case END -> setPopup(lock.moved(FAR));
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case OPEN -> proposeDetail(PullOperation.LOCK);
            default -> Effect.NONE;
        };
    }

    /** Enter on a method proposes the update: the popup waits behind the confirmation, and Esc there comes back to it. */
    private Effect updateCommand(PullPopup.Update update, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(update.moved(-1));
            case MOVE_DOWN -> setPopup(update.moved(1));
            case HOME -> setPopup(update.moved(-FAR));
            case END -> setPopup(update.moved(FAR));
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case OPEN -> proposePull(PullOperation.UPDATE_BRANCH);
            default -> Effect.NONE;
        };
    }

    /** Enter on an effort proposes the review: the popup waits behind the confirmation, and Esc there comes back to it. */
    private Effect copilotCommand(PullPopup.Copilot copilot, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(copilot.moved(-1));
            case MOVE_DOWN -> setPopup(copilot.moved(1));
            case HOME -> setPopup(copilot.moved(-FAR));
            case END -> setPopup(copilot.moved(FAR));
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case OPEN -> proposeDetail(PullOperation.COPILOT_REVIEW);
            default -> Effect.NONE;
        };
    }

    /**
     * The key R: a reply to {@code comment}, or to the row under the cursor, that quotes it and mentions its author.
     * A comment on the diff is answered on GitHub, where its thread is.
     */
    private Effect openReply(Optional<Comment> comment) {
        Optional<Comment> target = comment.or(() -> state.open().work().detail().flatMap(detail -> {
            List<Comment> rows = detail.conversation();
            return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(detail.clampedCursor()));
        }));
        if (target.isEmpty()) {
            return openComposer(PullPopup.Compose.blank());
        }
        if (target.get().inline()) {
            setReader(Optional.empty());
            updateDetail(detail -> detail.withNote(Optional.of(
                    Note.refused("Reply to a diff comment on GitHub, in its thread: o opens the pull request"))));
            return Effect.NONE;
        }
        return openComposer(
                PullPopup.Compose.replyingTo(target.get(), state.picker().login()));
    }

    /** The key c, or R: the comment composer, once the pull request or issue is on screen. */
    private Effect openComposer(PullPopup.Compose compose) {
        return openEditor(_ -> {
            setReader(Optional.empty());
            updateDetail(detail -> detail.withPopup(Optional.of(compose)));
            return Effect.NONE;
        });
    }

    /** The description editor, filled with the description GitHub has. */
    private Effect openBodyEditor() {
        Optional<Editable> item = editable();
        if (item.isEmpty() || detailBusy(state.open())) {
            return Effect.NONE;
        }
        setReader(Optional.empty());
        return openEditor(current -> {
            updateDetail(detail -> detail.withPopup(Optional.of(PullPopup.Body.of(current.body()))));
            return Effect.NONE;
        });
    }

    /**
     * The editor of one of the user's own comments, filled with the text GitHub has. Another person's comment, and a
     * review's text, which GitHub edits as a review, are refused with the reason.
     */
    private Effect openCommentEditor(Comment comment) {
        if (detailBusy(state.open())) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        Optional<String> refusal = !mine(comment)
                ? Optional.of("You can edit only your own comments")
                : comment.id() <= 0
                        ? Optional.of(
                                comment.nodeId().isBlank()
                                        ? "GitHub gave no id for this comment: refresh with r"
                                        : "A review's text is not edited as a comment: do it on GitHub")
                        : Optional.empty();
        if (refusal.isPresent()) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        setReader(Optional.empty());
        return openEditor(_ -> {
            updateDetail(detail -> detail.withPopup(Optional.of(PullPopup.Body.editing(comment))));
            return Effect.NONE;
        });
    }

    /** Whether the signed-in user wrote {@code comment}: unknown before the login is read, so never. */
    private boolean mine(Comment comment) {
        return state.picker().login().filter(comment.author()::equalsIgnoreCase).isPresent();
    }

    private Effect pasteClipboard() {
        if (state.typingRepoName() || state.quitAsked() || state.doctor().isPresent()) {
            return Effect.NONE;
        }
        boolean typing = state.editingText() || filtering() || typingScope();
        return typing ? new Effect.ReadClipboard() : Effect.NONE;
    }

    /**
     * The clipboard could not be read: the terminal's own paste key still works. An editor over the repository says so
     * itself, as it covers the repository's note.
     */
    public void onClipboardUnread() {
        String reason = "Cannot read the clipboard here: paste with the terminal's key, ctrl+shift+v on most terminals";
        switch (state.repoPopup().orElse(null)) {
            case RepoPopup.NewIssue issue when issue.writing() -> setRepoPopup(issue.withNote(Optional.of(reason)));
            case RepoPopup.NewPull pull when pull.writing() -> setRepoPopup(pull.withNote(reason));
            case RepoPopup.Commit commit when commit.writing() -> setRepoPopup(commit.withNote(reason));
            case RepoPopup.NewTag tag when tag.writing() -> setRepoPopup(tag.withNote(reason));
            case RepoPopup.Settings settings
            when settings.editing().isPresent() -> setRepoPopup(settings.withNote(Note.refused(reason)));
            case RepoPopup.CommitCompose compose when compose.writing() -> setRepoPopup(compose.withNote(reason));
            case RepoPopup.Dispatch dispatch
            when dispatch.writing() -> setRepoPopup(dispatch.withNote(Optional.of(reason)));
            case null, default -> showNote(Note.refused(reason));
        }
    }

    /**
     * Pasted text goes into the open editor, a title staying on one line, or into the filter or the scope typed, on one
     * line. The name typed to confirm a deletion must be typed: a paste there is ignored, as it is everywhere else.
     */
    private Effect paste(String text) {
        // The help covers every editor: its keyword is the only text the keys can be
        if (state.helpVisible()) {
            text.strip().replaceAll("\\s*\\R\\s*", " ").codePoints().forEach(this::typeHelp);
            return Effect.NONE;
        }
        if (!state.typingRepoName() && (filtering() || typingScope())) {
            // A branch or tag name has no space, and a space in the branch picker marks the branch under the cursor
            String line = state.pickingBranch()
                            || state.pickingBase()
                            || state.repoPopup()
                                    .filter(RepoPopup.Tags.class::isInstance)
                                    .isPresent()
                            || state.repoPopup()
                                    .filter(RepoPopup.Topics.class::isInstance)
                                    .isPresent()
                    ? text.replaceAll("\\s+", "")
                    : text.strip().replaceAll("\\s*\\R\\s*", " ");
            // A keyword may ask GitHub for what it filters on, as soon as it is whole
            return Effect.all(line.codePoints().mapToObj(this::type).toList());
        }
        if (state.savedReplies().isPresent()) {
            SavedReplies replies = state.savedReplies().get();
            return setReplies(
                    state.completingEditor().orElseThrow(),
                    replies.withFilter(typedInto(replies.filter(), text.replaceAll("\\s+", " "))));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.NewIssue issue && issue.writing()) {
            return typeIntoDraft(issue, text);
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Dispatch dispatch && dispatch.writing()) {
            return typeIntoDispatch(dispatch, text);
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Commit commit && commit.writing()) {
            if (commit.focus() == RepoPopup.Field.AMEND)
                return text.equals(" ") ? commitCommand(commit, Command.MARK) : Effect.NONE;
            return setRepoPopup(commit.withMessage(typed(commit.message(), commit.focus(), text)));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Settings settings
                && settings.editing().isPresent()) {
            // GitHub refuses a line break or a control character in a description
            String line = text.replaceAll("(\\R|\\p{Cntrl})+", " ");
            return setRepoPopup(settings.withEditing(settings.editing().map(description -> description.typed(line))));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.NewTag tag && tag.writing()) {
            return setRepoPopup(tag.withMessage(typed(tag.message(), tag.focus(), text)));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.CommitCompose compose && compose.writing()) {
            return setRepoPopup(compose.with(compose.edit().typed(text)));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.NewPull pull && pull.writing()) {
            return typeIntoPull(pull, text);
        }
        return switch (state.detailPopup().or(state::discussionPopup).orElse(null)) {
            case PullPopup.Title title -> setPopup(title.typed(text.replaceAll("\\R+", " ")));
            // A branch name has no space
            case PullPopup.LinkBranch branch ->
                setPopup(branch.withName(branch.name().typed(text.replaceAll("\\s+", ""))));
            case PullPopup.Body body -> bodyEdited(body.with(body.edit().typed(text)));
            // The preview is read-only: Ctrl+P or Esc goes back to the source first
            case PullPopup.Compose compose when compose.previewing() -> Effect.NONE;
            case PullPopup.Compose compose -> typing(compose.with(compose.edit().typed(text)));
            case PullPopup.ReviewCompose compose
            when compose.writing() ->
                completingEdited(compose.with(compose.edit().typed(text)));
            case PullPopup.Review review
            when review.writing() -> completingEdited(review.with(review.edit().typed(text)));
            case PullPopup.Relations relations
            when relations.add().isPresent() -> {
                PullPopup.Relations.Add add = relations.add().get();
                yield setAdd(relations, add.withQuery(add.query().typed(text.replaceAll("\\R+", " "))));
            }
            case null, default -> Effect.NONE;
        };
    }

    /** A popup over the pull request takes the keys while it is open. */
    private Effect popupCommand(PullPopup popup, Command command) {
        return switch (popup) {
            case PullPopup.Title title -> titleCommand(title, command);
            case PullPopup.Body body -> bodyCommand(body, command);
            case PullPopup.Compose compose -> composeCommand(compose, command);
            case PullPopup.ReviewCompose compose -> reviewComposeCommand(compose, command);
            case PullPopup.Review review -> reviewCommand(review, command);
            case PullPopup.Labels labels -> labelsCommand(labels, command);
            case PullPopup.Diff diff ->
                diffCommand(diff, command, true, this::setDiff, () -> setPopup(Optional.empty()));
            case PullPopup.Commits commits -> commitsCommand(commits, command);
            case PullPopup.Links links -> linksCommand(links, command);
            case PullPopup.Stack stack -> stackCommand(stack, command);
            case PullPopup.StackMerge merge -> stackMergeCommand(merge, command);
            case PullPopup.Merge merge -> mergeCommand(merge, command);
            case PullPopup.CleanUp cleanUp -> cleanUpCommand(cleanUp, command);
            case PullPopup.Moderate moderate -> moderateCommand(moderate, command);
            case PullPopup.React react -> reactCommand(react, command);
            case PullPopup.Copilot copilot -> copilotCommand(copilot, command);
            case PullPopup.Update update -> updateCommand(update, command);
            case PullPopup.Transfer transfer -> transferCommand(transfer, command);
            case PullPopup.Base base -> baseCommand(base, command);
            case PullPopup.LinkBranch branch ->
                branch.picking()
                        .map(base -> branchBaseCommand(branch, base, command))
                        .orElseGet(() -> linkBranchCommand(branch, command));
            case PullPopup.Lock lock -> lockCommand(lock, command);
            case PullPopup.Checks checks -> checksCommand(checks, command);
            case PullPopup.Relations relations -> relationsCommand(relations, command);
        };
    }

    private Effect titleCommand(PullPopup.Title title, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case FOLD -> setPopup(title.left());
            case UNFOLD -> setPopup(title.right());
            case HOME -> setPopup(title.home());
            case END -> setPopup(title.end());
            case BACKSPACE -> setPopup(title.backspace());
            case DELETE -> setPopup(title.delete());
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case OPEN, SAVE ->
                finishEdit(
                        title.change(),
                        PullOperation.RENAME,
                        title.text().isBlank()
                                ? (issueOpen() ? "An issue needs a title" : "A pull request needs a title")
                                : "The title is unchanged");
            default -> Effect.NONE;
        };
    }

    /**
     * The description editor: Enter breaks the line and Ctrl+S proposes the new text. Esc with unsaved edits asks
     * first, so a stray Esc never loses them.
     */
    private Effect bodyCommand(PullPopup.Body body, Command command) {
        int width = AppView.bodyTextWidth(this.width);
        int page = Math.max(1, AppView.readerRows(height) - 1);
        Optional<Effect> picked = completionKey(body, command, popup -> bodyEdited((PullPopup) popup));
        if (picked.isPresent()) {
            return picked.get();
        }
        if (command == Command.SAVE && state.discussionPopup().isPresent()) return discussions.changeBody(body);
        Effect effect = bodyKey(body, command, width, page);
        return effect == Effect.NONE ? readCompletion() : effect;
    }

    private Effect bodyKey(PullPopup.Body body, Command command, int width, int page) {
        TextEdit edit = body.edit();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(body.with(edit.up(width)));
            case MOVE_DOWN -> setPopup(body.with(edit.down(width)));
            case PAGE_UP -> setPopup(body.with(edit.up(width, page)));
            case PAGE_DOWN -> setPopup(body.with(edit.down(width, page)));
            case FOLD -> setPopup(body.with(edit.left()));
            case UNFOLD -> setPopup(body.with(edit.right()));
            case HOME -> setPopup(body.with(edit.home()));
            case END -> setPopup(body.with(edit.end()));
            case BACKSPACE -> setPopup(body.with(edit.backspace()));
            case DELETE -> setPopup(body.with(edit.delete()));
            case OPEN -> setPopup(body.with(edit.newline()));
            case SAVE ->
                finishEdit(
                        body.change(),
                        body.operation(),
                        body.comment().isEmpty()
                                ? "The description is unchanged"
                                : body.edit().text().isBlank()
                                        ? "A comment cannot be blank: delete it with H"
                                        : "The comment is unchanged");
            case CLOSE_OVERLAY ->
                body.changed() && !body.discarding() ? setPopup(body.askingToDiscard()) : setPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /**
     * The comment composer, which takes the keys as the description editor does: Ctrl+S proposes the comment, and Esc
     * with unsent text asks first.
     */
    private Effect composeCommand(PullPopup.Compose compose, Command command) {
        if (compose.previewing()) {
            return previewCommand(compose, command);
        }
        int width = AppView.bodyTextWidth(this.width);
        int page = Math.max(1, AppView.readerRows(height) - 1);
        TextEdit edit = compose.edit();
        Optional<Effect> picked = completionKey(compose, command, popup -> typing((PullPopup.Compose) popup));
        if (picked.isPresent()) {
            return picked.get();
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> typing(compose.with(edit.up(width)));
            case MOVE_DOWN -> typing(compose.with(edit.down(width)));
            case PAGE_UP -> typing(compose.with(edit.up(width, page)));
            case PAGE_DOWN -> typing(compose.with(edit.down(width, page)));
            case FOLD -> typing(compose.with(edit.left()));
            case UNFOLD -> typing(compose.with(edit.right()));
            case HOME -> typing(compose.with(edit.home()));
            case END -> typing(compose.with(edit.end()));
            case BACKSPACE -> typing(compose.with(edit.backspace()));
            case DELETE -> typing(compose.with(edit.delete()));
            case OPEN -> typing(compose.with(edit.newline()));
            case PREVIEW -> setPopup(compose.previewToggled());
            case SAVE -> proposeComment(compose);
            case CLOSE_OVERLAY ->
                compose.changed() && !compose.discarding()
                        ? setPopup(compose.askingToDiscard())
                        : setPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /**
     * The composer showing the comment laid out as the conversation shows it: the arrows scroll, Ctrl+S proposes it as
     * from the source, and Ctrl+P or Esc goes back to the source.
     */
    private Effect previewCommand(PullPopup.Compose compose, Command command) {
        int visible = AppView.readerRows(height);
        int last = CommentText.layout(
                                compose.edit().text(),
                                AppView.readerTextWidth(width),
                                state.open().textLinks())
                        .size()
                - visible;
        OptionalInt moved = scrollStep(command, Math.max(1, visible - 1));
        if (moved.isPresent()) {
            return setPopup(compose.previewAt(compose.preview().orElse(0) + moved.getAsInt(), last));
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case PREVIEW, CLOSE_OVERLAY -> setPopup(compose.previewToggled());
            case SAVE -> proposeComment(compose);
            default -> Effect.NONE;
        };
    }

    /** Ctrl+S in the composer: nothing to post keeps it open, so the reason shows beside the text it is about. */
    private Effect proposeComment(PullPopup.Compose compose) {
        if (state.discussionPopup().isPresent()) return discussions.post(compose);
        if (compose.change().isEmpty()) {
            updateDetail(detail -> detail.withNote(Optional.of(Note.refused(compose.nothingToPost()))));
            return Effect.NONE;
        }
        if (compose.followUp()) {
            setPopup(compose.scrolledTo(0));
        }
        return proposeDetail(PullOperation.COMMENT);
    }

    /** An edit in the composer: the reason an earlier Ctrl+S gave goes, since the text changed. */
    private Effect typing(PullPopup.Compose compose) {
        if (state.discussionPopup().isPresent()) return completingEdited(compose);
        updateDetail(detail -> detail.withPopup(Optional.of(compose)).withNote(Optional.empty()));
        return readCompletion();
    }

    /** An edit in the description editor. */
    private Effect bodyEdited(PullPopup body) {
        setPopup(body);
        return readCompletion();
    }

    /**
     * The keys the offered mentions or references take while a word is typed: the arrows choose, Enter or Tab puts the
     * choice in place of the word, and Esc closes the choices, leaving the editor open. Ctrl+R opens the saved replies,
     * which take every key until they close. Empty for the editor's own keys.
     *
     * @param apply what the editor does after an edit, given the editor with the choice in place
     */
    private Optional<Effect> completionKey(Completing editor, Command command, Function<Completing, Effect> apply) {
        if (state.savedReplies().isPresent()) {
            return Optional.of(savedRepliesKey(editor, command, apply));
        }
        if (command == Command.SAVED_REPLIES && editor.completing().isPresent()) {
            return Optional.of(openSavedReplies(editor));
        }
        Optional<Completion.Offer> shown = state.completionOffer();
        Optional<TextEdit> text = editor.completing();
        if (shown.isEmpty() || text.isEmpty()) {
            return Optional.empty();
        }
        TextEdit edit = text.get();
        Completion completion = editor.completion();
        Completion.Offer offer = shown.get();
        int size = offer.choices().size();
        return switch (command) {
            case MOVE_UP, MOVE_DOWN ->
                offer.picking()
                        ? Optional.of(setEditor(
                                editor.withCompletion(completion.moved(command == Command.MOVE_UP ? -1 : 1, size))))
                        : Optional.empty();
            case OPEN, NEXT_TAB -> {
                if (!offer.picking()) {
                    yield Optional.empty();
                }
                Completion.Choice choice = offer.choices().get(Math.min(completion.cursor(), size - 1));
                yield Optional.of(apply.apply(
                        editor.completed(Completion.accepted(edit, offer.word(), choice), completion.edited())));
            }
            case CLOSE_OVERLAY -> Optional.of(setEditor(editor.withCompletion(completion.dismissing(offer.word()))));
            default -> Optional.empty();
        };
    }

    /** Lists the saved replies under the text, asking GitHub the first time, and again after a failure. */
    private Effect openSavedReplies(Completing editor) {
        SavedReplies replies = editor.completion().replies().opened();
        if (!replies.unread()) {
            return setReplies(editor, replies);
        }
        long id = nextId();
        setReplies(editor, replies.asking(id));
        return new Effect.LoadSavedReplies(id);
    }

    /** The keys of the open saved replies: Enter or Tab inserts the chosen one at the cursor, Esc closes the list. */
    private Effect savedRepliesKey(Completing editor, Command command, Function<Completing, Effect> apply) {
        Completion completion = editor.completion();
        SavedReplies replies = completion.replies();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setReplies(editor, replies.moved(-1));
            case MOVE_DOWN -> setReplies(editor, replies.moved(1));
            case BACKSPACE ->
                replies.filter().isEmpty()
                        ? Effect.NONE
                        : setReplies(editor, replies.withFilter(erasedFrom(replies.filter())));
            case OPEN, NEXT_TAB ->
                replies.chosen()
                        .map(reply -> apply.apply(editor.completed(
                                editor.completing().orElseThrow().typed(reply.body()),
                                completion.withReplies(replies.closed()).edited())))
                        .orElse(Effect.NONE);
            case CLOSE_OVERLAY, SAVED_REPLIES -> setReplies(editor, replies.closed());
            default -> Effect.NONE;
        };
    }

    private Effect setReplies(Completing editor, SavedReplies replies) {
        return setEditor(editor.withCompletion(editor.completion().withReplies(replies)));
    }

    /** The saved replies, for the editor that asked for them. */
    public void onSavedReplies(long requestId, List<SavedReply> replies) {
        updateCompletion(
                completion -> completion.replies().requestId() == requestId,
                c -> c.withReplies(c.replies().withRead(replies)));
    }

    public void onSavedRepliesFailure(long requestId, String message) {
        updateCompletion(
                completion -> completion.replies().requestId() == requestId,
                c -> c.withReplies(c.replies().withFailure("Cannot read your saved replies: " + message)));
    }

    /** Puts the editor back where it is shown: over the open pull request or issue, or over the repository. */
    private Effect setEditor(Completing editor) {
        return switch (editor) {
            case PullPopup popup -> setPopup(popup);
            case RepoPopup popup -> setRepoPopup(popup);
            default -> throw new IllegalStateException("An editor is a popup: " + editor);
        };
    }

    /** An edit in an editor that completes: it is shown, then what the word typed needs is asked for. */
    private Effect completingEdited(Completing editor) {
        setEditor(editor);
        return readCompletion();
    }

    /**
     * Asks for the list a mention or a reference needs, the first time its sign is typed in the editor: the assignable
     * users for {@code @}, the issues and pull requests for {@code #}. Each is read once per editor.
     */
    private Effect readCompletion() {
        if (state.open() == null) {
            return Effect.NONE;
        }
        Optional<Completing> editor = state.completingEditor();
        if (editor.isEmpty()) {
            return Effect.NONE;
        }
        Completion completion = editor.get().completion();
        Optional<Completion.Word> typed =
                completion.active(editor.get().completing().orElseThrow());
        Optional<String> lookup = typed.flatMap(word -> completion.lookup(word, state.heldItems()));
        if (lookup.isPresent()) {
            long id = nextId();
            setEditor(editor.get()
                    .withCompletion(completion.withSearch(completion.search().scheduled(id, lookup.get()))));
            return new Effect.SearchReferences(id, state.open().repo(), lookup.get(), Completion.PAUSE);
        }
        if (completion.search().waiting() != 0
                && typed.map(Completion::searchKey)
                        .filter(completion.search().waitingFor()::equals)
                        .isEmpty()) {
            setEditor(editor.get()
                    .withCompletion(completion.withSearch(completion.search().cancelled())));
        }
        Optional<Completion.Word> word = typed.filter(completion::unread);
        if (word.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        boolean mention = word.get().sign() == '@';
        setEditor(editor.get().withCompletion(mention ? completion.askingPeople(id) : completion.askingItems(id)));
        RepoRef repo = state.open().repo();
        return mention ? new Effect.LoadAssignees(id, repo) : new Effect.LoadReferences(id, repo);
    }

    /** Applies a change to the completion of the editor that {@code asked} for it, if it is still open. */
    private void updateCompletion(Predicate<Completion> asked, UnaryOperator<Completion> change) {
        if (state.open() == null) {
            return;
        }
        RepoWork work = state.open().work();
        Optional<Completion.Choice> chosen = chosenCompletion();
        Stream.of(
                        work.detail().flatMap(DetailScreen::popup),
                        work.popup(),
                        work.discussion().flatMap(DiscussionScreen::popup))
                .flatMap(Optional::stream)
                .filter(Completing.class::isInstance)
                .map(Completing.class::cast)
                .filter(editor -> asked.test(editor.completion()))
                .findFirst()
                .ifPresent(editor -> setEditor(editor.withCompletion(change.apply(editor.completion()))));
        chosen.ifPresent(this::chooseCompletion);
    }

    /** The choice Enter would take, once the arrows moved to it. */
    private Optional<Completion.Choice> chosenCompletion() {
        return state.completingEditor()
                .map(editor -> editor.completion().cursor())
                .filter(cursor -> cursor > 0)
                .flatMap(cursor -> state.completionOffer()
                        .map(Completion.Offer::choices)
                        .filter(choices -> cursor < choices.size())
                        .map(choices -> choices.get(cursor)));
    }

    /** Back on {@code choice} after an answer added others above it: Enter must take the one the user moved to. */
    private void chooseCompletion(Completion.Choice choice) {
        List<String> labels = state.completionOffer().map(Completion.Offer::choices).orElse(List.of()).stream()
                .map(Completion.Choice::label)
                .toList();
        int index = labels.indexOf(choice.label());
        if (index >= 0) {
            state.completingEditor()
                    .ifPresent(editor ->
                            setEditor(editor.withCompletion(editor.completion().withCursor(index))));
        }
    }

    /**
     * The issues and pull requests offered after {@code #}, for the editor that asked for them. The word typed since may
     * need more: it is looked up then.
     */
    public Effect onReferences(long requestId, List<WorkItem> items) {
        if (!completionAsked(completion -> completion.itemsId() == requestId)) {
            return Effect.NONE;
        }
        updateCompletion(completion -> completion.itemsId() == requestId, c -> c.withItems(items));
        return readCompletion();
    }

    /**
     * The pause after a reference was typed has ended: whether its lookup still goes to GitHub. A later word replaced
     * it, or the editor closed, and nothing is sent.
     */
    public boolean startReferenceSearch(long requestId) {
        if (!completionAsked(completion -> completion.search().waiting() == requestId)) {
            return false;
        }
        updateCompletion(
                completion -> completion.search().waiting() == requestId,
                c -> c.withSearch(c.search().sent(requestId)));
        return true;
    }

    /** What a lookup of a reference found, kept for its query while the editor is open. */
    public void onReferenceSearch(long requestId, List<WorkItem> items) {
        updateCompletion(
                completion -> completion.search().queryOf(requestId).isPresent(),
                c -> c.withSearch(
                        c.search().answered(c.search().queryOf(requestId).orElseThrow(), items)));
    }

    /** A lookup failed: the list read first stays, with the reason under it. */
    public void onReferenceSearchFailure(long requestId, String message) {
        updateCompletion(
                completion -> completion.search().queryOf(requestId).isPresent(),
                c -> c.withSearch(
                        c.search().failed(c.search().queryOf(requestId).orElseThrow(), message)));
    }

    /** Whether an editor still open asked for the answer. */
    private boolean completionAsked(Predicate<Completion> asked) {
        if (state.open() == null) {
            return false;
        }
        RepoWork work = state.open().work();
        return Stream.of(
                        work.detail().flatMap(DetailScreen::popup),
                        work.popup(),
                        work.discussion().flatMap(DiscussionScreen::popup))
                .flatMap(Optional::stream)
                .filter(Completing.class::isInstance)
                .map(Completing.class::cast)
                .anyMatch(editor -> asked.test(editor.completion()));
    }

    public void onReferencesFailure(long requestId, String message) {
        updateCompletion(
                completion -> completion.itemsId() == requestId,
                c -> c.withFailure("Cannot read the issues and pull requests: " + message));
    }

    /**
     * The label or assignee picker. In the label picker, {@code /} types a name that filters the labels; Enter on a name
     * no label has proposes creating it, and Delete proposes deleting the label under the cursor from the repository.
     * Enter in the confirmation sends the change; Esc clears the filter, then closes.
     */
    private Effect labelsCommand(PullPopup.Labels labels, Command command) {
        if (labels.lookup().checking() && command != Command.CLOSE_OVERLAY && command != Command.QUIT)
            return Effect.NONE;
        if (labels.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (labels.proposed().isPresent()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> startLabelChange(labels, labels.proposed().get());
                case CLOSE_OVERLAY -> setPopup(labels.proposing(Optional.empty()));
                default -> Effect.NONE;
            };
        }
        int page = Math.max(1, AppView.readerRows(height) - 1);
        String filter = labels.filter();
        if (labels.typing()) {
            return switch (command) {
                case BACKSPACE -> filter.isEmpty() ? Effect.NONE : filterNames(labels, erasedFrom(filter));
                case CLOSE_OVERLAY -> setPopup(labels.withFilter("").typing(false));
                case OPEN -> labels.onNew() ? typedName(labels) : setPopup(labels.typing(false));
                case MOVE_UP -> setPopup(labels.moved(-1));
                case MOVE_DOWN -> setPopup(labels.moved(1));
                case PAGE_UP -> setPopup(labels.moved(-page));
                case PAGE_DOWN -> setPopup(labels.moved(page));
                default -> Effect.NONE;
            };
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(labels.moved(-1));
            case MOVE_DOWN -> setPopup(labels.moved(1));
            case PAGE_UP -> setPopup(labels.moved(-page));
            case PAGE_DOWN -> setPopup(labels.moved(page));
            case HOME -> setPopup(labels.moved(-FAR));
            case END -> setPopup(labels.moved(FAR));
            case MARK -> setPopup(labels.toggled());
            case START_FILTER -> labels.findable() ? setPopup(labels.typing(true)) : Effect.NONE;
            case DELETE -> labels.editsRepository() ? proposeLabelDeletion(labels) : Effect.NONE;
            case CLOSE_OVERLAY -> filter.isEmpty() ? setPopup(Optional.empty()) : setPopup(labels.withFilter(""));
            case OPEN -> {
                if (labels.onNew()) {
                    yield typedName(labels);
                }
                yield labels.available().isEmpty()
                        ? setPopup(Optional.empty())
                        : finishEdit(
                                labels.change(),
                                labels.picking().operation(),
                                "The " + labels.picking().plural() + " are unchanged");
            }
            default -> Effect.NONE;
        };
    }

    /**
     * Enter on a name the picker lacks: a label is proposed for creation in the repository; a reviewer joins the picker,
     * ticked, as long as a team is one of the repository's owner, the only teams GitHub asks.
     */
    private Effect typedName(PullPopup.Labels labels) {
        if (labels.picking() == Picking.LABELS) {
            return proposeLabelCreation(labels);
        }
        String name = labels.newName().orElseThrow();
        String owner = state.open().repo().owner();
        if (Reviewers.isTeam(name) && !name.substring(0, name.indexOf('/')).equalsIgnoreCase(owner)) {
            return setPopup(labels.refused("Only a team of " + owner + " can review here"));
        }
        if (Reviewers.isTeam(name)) return setPopup(labels.withTyped(name));
        return lookupLogin(labels, true);
    }

    private Effect filterNames(PullPopup.Labels labels, String filter) {
        PullPopup.Labels next = labels.withFilter(filter);
        return next.acceptsLogin(filter.strip()) ? lookupLogin(next, false) : setPopup(next);
    }

    private Effect lookupLogin(PullPopup.Labels labels, boolean exact) {
        long id = nextId();
        setPopup(labels.looking(labels.lookup().author(), id, exact));
        return new Effect.LookupLogin(id, labels.filter().strip(), exact);
    }

    private Optional<PullPopup.Labels> loginPicker(long id) {
        return state.detailPopup()
                .filter(PullPopup.Labels.class::isInstance)
                .map(PullPopup.Labels.class::cast)
                .filter(labels -> labels.lookup().id() == id);
    }

    boolean awaitingLogin(long id) {
        return loginPicker(id).isPresent();
    }

    void onLoginSuggestions(long id, List<String> users) {
        loginPicker(id).ifPresent(labels -> setPopup(labels.suggested(users)));
    }

    void onLogin(long id, Optional<String> login) {
        loginPicker(id).ifPresent(labels -> {
            if (login.filter(labels::acceptsLogin)
                    .filter(labels.filter().strip()::equalsIgnoreCase)
                    .isPresent()) {
                setPopup(labels.withTyped(login.orElseThrow()));
            } else {
                onLoginFailure(id, "No GitHub user named " + labels.filter().strip());
            }
        });
    }

    void onLoginFailure(long id, String message) {
        loginPicker(id)
                .ifPresent(labels -> setPopup(labels.refused(message)
                        .typing(labels.typing())
                        .looking(labels.lookup().author(), 0, false)));
    }

    private Effect proposeLabelCreation(PullPopup.Labels labels) {
        String name = labels.newName().orElseThrow();
        return setPopup(labels.proposing(Optional.of(PullPopup.Labels.RepoLabel.creation(name))));
    }

    /** Delete on a label: the confirmation waits while GitHub counts the items that would lose it. */
    private Effect proposeLabelDeletion(PullPopup.Labels labels) {
        Optional<String> name = labels.selected();
        if (name.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setPopup(labels.proposing(Optional.of(PullPopup.Labels.RepoLabel.deletion(name.get(), id))));
        return new Effect.CountLabelUses(id, state.open().repo(), name.get());
    }

    /** Enter in the confirmation of a label creation or deletion: the only place a repository's labels change. */
    private Effect startLabelChange(PullPopup.Labels labels, PullPopup.Labels.RepoLabel change) {
        long id = nextId();
        setPopup(labels.started(id));
        RepoRef repo = state.open().repo();
        return change.create()
                ? new Effect.CreateLabel(id, repo, change.name())
                : new Effect.DeleteLabel(id, repo, change.name());
    }

    /** The label picker open over the pull request or issue, if any. */
    private Optional<PullPopup.Labels> labelPicker() {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .detail()
                .flatMap(DetailScreen::popup)
                .filter(PullPopup.Labels.class::isInstance)
                .map(PullPopup.Labels.class::cast);
    }

    /** The count of the items that would lose the label, for the deletion that asked for it. */
    public void onLabelUses(long requestId, LabelClient.LabelUses uses) {
        countedLabel(requestId, change -> change.counted(uses));
    }

    /** The count could not be read: the deletion can still be confirmed, without it. */
    public void onLabelUsesFailure(long requestId) {
        countedLabel(requestId, PullPopup.Labels.RepoLabel::uncounted);
    }

    private void countedLabel(long requestId, UnaryOperator<PullPopup.Labels.RepoLabel> change) {
        labelPicker()
                .filter(picker -> picker.proposed()
                        .flatMap(PullPopup.Labels.RepoLabel::counting)
                        .filter(id -> id == requestId)
                        .isPresent())
                .ifPresent(picker -> setPopup(picker.proposing(
                        Optional.of(change.apply(picker.proposed().get())))));
    }

    /** GitHub has created the label: it is ticked in the picker, and Enter puts it on the item. */
    public void onLabelCreated(long requestId, List<String> names, Map<String, Integer> colors) {
        runningLabelChange(requestId)
                .ifPresent(picker -> setPopup(picker.created(
                        names,
                        colors,
                        "Created the label " + picker.proposed().orElseThrow().name() + " in "
                                + state.open().repo().fullName())));
    }

    /**
     * GitHub has deleted the label, from the repository and from every item that carried it: the pull request or the
     * issue, when it had it, and the lists are read again.
     */
    public Effect onLabelDeleted(long requestId) {
        Optional<PullPopup.Labels> picker = runningLabelChange(requestId);
        if (picker.isEmpty()) {
            return Effect.NONE;
        }
        String name = picker.get().proposed().orElseThrow().name();
        boolean onItem = picker.get().current().contains(name);
        setPopup(picker.get()
                .deleted(
                        name,
                        "Deleted the label " + name + " from "
                                + state.open().repo().fullName()));
        // GitHub took it off every item: the dashboard, read once, would show it until a refresh
        RepoRef repo = state.open().repo();
        UnaryOperator<WorkItem> unlabelled =
                item -> item.repo().equals(repo) && item.labels().stream().anyMatch(name::equalsIgnoreCase)
                        ? item.withShown(
                                item.title(),
                                item.draft(),
                                item.labels().stream()
                                        .filter(label -> !label.equalsIgnoreCase(name))
                                        .toList(),
                                item.labelColors())
                        : item;
        setDashboard(state.dashboard().withRelabelled(unlabelled));
        showInSearch(unlabelled);
        Effect item = !onItem
                ? Effect.NONE
                : issueOpen()
                        ? loadIssue(EnumSet.of(IssueScreen.Part.HEAD))
                        : loadPull(EnumSet.of(PullScreen.Part.HEAD));
        return new Effect.Batch(List.of(item, loadWork()));
    }

    /** GitHub refused the creation or the deletion: the labels stay as they were, with its reason. */
    public void onLabelRefused(long requestId, String message) {
        runningLabelChange(requestId).ifPresent(picker -> setPopup(picker.refused("Not changed: " + message)));
    }

    private Optional<PullPopup.Labels> runningLabelChange(long requestId) {
        return labelPicker()
                .filter(picker -> picker.running().filter(id -> id == requestId).isPresent());
    }

    private Effect setDiff(PullPopup.Diff diff) {
        return setPopup(diff);
    }

    /**
     * The keys of a diff: of the pull request, where Tab shows the commits, or of one commit over the commits, where
     * Esc goes back to them.
     *
     * @param set puts the scrolled diff back where it is shown
     * @param close what Esc does once no range is marked: Enter never closes, it goes to a file from the index
     */
    private Effect diffCommand(
            PullPopup.Diff diff,
            Command command,
            boolean onGitHub,
            Function<PullPopup.Diff, Effect> set,
            Supplier<Effect> close) {
        Optional<PullPopup.CommitComments.Deletion> deletion =
                diff.comments().flatMap(PullPopup.CommitComments::deletion);
        if (deletion.isPresent()) {
            return deletionCommand(diff, deletion.get(), command, set);
        }
        Optional<PullPopup.ReviewThreads.Deletion> removal = diff.threads().flatMap(PullPopup.ReviewThreads::deletion);
        if (removal.isPresent()) {
            return reviewDeletionCommand(diff, removal.get(), command, set);
        }
        Optional<PullPopup.ReviewThreads.Resolution> resolution =
                diff.threads().flatMap(PullPopup.ReviewThreads::resolution);
        if (resolution.isPresent()) {
            return resolutionCommand(diff, resolution.get(), command, set);
        }
        Optional<PullPopup.Viewed.Toggle> toggle = diff.viewed().flatMap(PullPopup.Viewed::toggle);
        if (toggle.isPresent()) {
            return viewedCommand(diff, toggle.get(), command, set);
        }
        DiffText.Layout layout = DiffText.layout(diff, AppView.readerTextWidth(width), onGitHub);
        int visible = AppView.diffRows(height, diff);
        int total = layout.rows().size();
        OptionalInt step = scrollStep(command, Math.max(1, visible - 1));
        if (step.isPresent()) {
            return set.apply(diff.movedTo(diff.cursor() + step.getAsInt(), visible, total));
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case FOLD -> set.apply(diff.openedAt(layout.previousFile(diff.cursor()), visible, total));
            case UNFOLD -> set.apply(diff.openedAt(layout.nextFile(diff.cursor()), visible, total));
            case MARK -> {
                if (diff.mark().isPresent()) {
                    yield set.apply(diff.marked(OptionalInt.empty()));
                }
                yield layout.anchorAt(diff.cursor()).isPresent()
                        ? set.apply(diff.marked(OptionalInt.of(diff.cursor())))
                        : Effect.NONE;
            }
            case CHANGE_SCOPE ->
                diff.commentable()
                        ? composeOnCommit(diff, layout)
                        : diff.reviewable() ? composeReview(diff, layout) : Effect.NONE;
            case EDIT_TITLE ->
                ownNoteAt(diff, layout)
                        .map(comment -> setRepoPopup(RepoPopup.CommitCompose.editing(
                                state.open().work().popup().orElseThrow(),
                                diff.commit().orElseThrow(),
                                comment)))
                        .or(() -> ownRemarkAt(diff, layout).map(note -> editReview(diff, note)))
                        .or(() -> draftAt(diff, layout)
                                .map(draft -> setPopup(PullPopup.ReviewCompose.amending(pullPopup(), draft))))
                        .orElse(Effect.NONE);
            case DELETE ->
                ownNoteAt(diff, layout)
                        .map(comment -> set.apply(diff.withComments(diff.comments()
                                .orElseThrow()
                                .withDeletion(Optional.of(new PullPopup.CommitComments.Deletion(
                                        comment, Optional.empty(), Optional.empty()))))))
                        .or(() -> ownRemarkAt(diff, layout)
                                .map(note -> set.apply(diff.withThreads(diff.threads()
                                        .orElseThrow()
                                        .withDeletion(Optional.of(new PullPopup.ReviewThreads.Deletion(
                                                note, Optional.empty(), Optional.empty())))))))
                        .or(() -> draftAt(diff, layout).map(this::dropPending))
                        .orElse(Effect.NONE);
            case REPLY ->
                threadAt(diff, layout)
                        .filter(thread -> !thread.comments().isEmpty())
                        .map(thread ->
                                setPopup(PullPopup.ReviewCompose.replying(pullPopup(), reviewedSha(diff), thread)))
                        .orElse(Effect.NONE);
            case CLOSE ->
                threadAt(diff, layout)
                        .map(thread -> set.apply(diff.withThreads(diff.threads()
                                .orElseThrow()
                                .withResolution(Optional.of(new PullPopup.ReviewThreads.Resolution(
                                        thread, Optional.empty(), Optional.empty()))))))
                        .orElse(Effect.NONE);
            case VIEW_DIFF ->
                viewedFileAt(diff, layout)
                        .map(path -> set.apply(diff.withViewed(diff.viewed()
                                .orElseThrow()
                                .withToggle(Optional.of(new PullPopup.Viewed.Toggle(
                                        path,
                                        diff.viewed().orElseThrow().of(path) != ViewedFiles.State.VIEWED,
                                        Optional.empty(),
                                        Optional.empty()))))))
                        .orElse(Effect.NONE);
            case APPROVE -> agents.openThread();
            case RESET -> inPullDiff(diff) ? openReview(Optional.of(pullPopup())) : Effect.NONE;
            case NEXT_TAB, PREVIOUS_TAB -> diff.commit().isEmpty() ? openCommits() : Effect.NONE;
            case COPY_SHA -> copySha(diff.commit());
            case OPEN_BROWSER ->
                pullUrl()
                        .<Effect>map(url -> new Effect.OpenUrl(atLines(
                                diff.commit()
                                        .map(commit -> url + "/commits/" + commit.sha())
                                        .orElse(url + "/files"),
                                diff,
                                onGitHub)))
                        .orElse(Effect.NONE);
            case CLOSE_OVERLAY -> diff.mark().isPresent() ? set.apply(diff.marked(OptionalInt.empty())) : close.get();
            // Enter never closes the diff: on a file of the index it goes to that file's patch
            case OPEN -> {
                OptionalInt target = layout.jumpFrom(diff.cursor());
                yield target.isPresent() ? set.apply(diff.openedAt(target.getAsInt(), visible, total)) : Effect.NONE;
            }
            default -> Effect.NONE;
        };
    }

    /**
     * The diff of a commit read from GitHub, outside a pull request, with the commit's comments read beside it: there
     * {@code c} comments on the commit.
     *
     * @param show puts the diff, still empty, where it is shown
     */
    private Effect commitDiff(Commit commit, Consumer<PullPopup.Diff> show) {
        long id = nextId();
        long comments = nextId();
        long checks = nextId();
        show.accept(PullPopup.Diff.loading(id, commit)
                .withComments(PullPopup.CommitComments.reading(
                        comments, state.picker().login()))
                .withAbout(PullPopup.About.reading(checks)));
        RepoRef repo = state.open().repo();
        return new Effect.Batch(List.of(
                new Effect.LoadCommitDiff(id, repo, commit.sha()),
                new Effect.LoadCommitComments(comments, repo, commit.sha()),
                new Effect.LoadCommitChecks(checks, repo, commit.sha())));
    }

    /** The key y on a commit: its full hash on the clipboard. */
    static Effect copySha(Optional<Commit> commit) {
        return commit.<Effect>map(chosen -> new Effect.Copy(chosen.sha(), "commit " + chosen.sha()))
                .orElse(Effect.NONE);
    }

    /** The comment under the cursor of a commit's diff, when the signed-in user wrote it: Delete offers to delete it. */
    static Optional<CommitComment> ownNoteAt(PullPopup.Diff diff, DiffText.Layout layout) {
        return diff.comments().flatMap(comments -> layout.noteAt(diff.cursor()).filter(comments::mine));
    }

    /** The user's own review comment under the cursor, which {@code e} edits and Delete deletes. */
    static Optional<ReviewThread.Note> ownRemarkAt(PullPopup.Diff diff, DiffText.Layout layout) {
        return diff.threads().flatMap(threads -> layout.remarkAt(diff.cursor()).filter(threads::mine));
    }

    /** Whether the cursor is on a comment of the user's own, of the commit or of a review, sent or pending. */
    static boolean onOwnComment(PullPopup.Diff diff, DiffText.Layout layout) {
        return ownNoteAt(diff, layout).isPresent()
                || ownRemarkAt(diff, layout).isPresent()
                || draftAt(diff, layout).isPresent();
    }

    /** The comment of the user's review, not sent yet, under the cursor: {@code e} edits it, Delete drops it. */
    static Optional<PendingComment> draftAt(PullPopup.Diff diff, DiffText.Layout layout) {
        return diff.threads().flatMap(threads -> layout.draftAt(diff.cursor()));
    }

    /** The review thread under the cursor, its heading or any of its comments: R replies in it, x resolves it. */
    static Optional<ReviewThread> threadAt(PullPopup.Diff diff, DiffText.Layout layout) {
        return diff.threads().flatMap(threads -> layout.threadAt(diff.cursor()));
    }

    /**
     * The file under the cursor of a pull request's whole diff, once GitHub said which are viewed: {@code v} marks it
     * as viewed or unmarks it.
     */
    static Optional<String> viewedFileAt(PullPopup.Diff diff, DiffText.Layout layout) {
        return diff.viewed().flatMap(PullPopup.Viewed::files).flatMap(files -> layout.pathAt(diff.cursor()));
    }

    /** The popup the pull request shows: the diff alone, or the commits with a diff over them. */
    private PullPopup pullPopup() {
        return state.open().work().pull().flatMap(PullScreen::popup).orElseThrow();
    }

    /** Whether {@code diff} is over the pull request, not over a commit of the history or of blame. */
    private boolean inPullDiff(PullPopup.Diff diff) {
        return diff.threads().isPresent()
                && state.open() != null
                && state.open()
                        .work()
                        .pull()
                        .flatMap(PullScreen::popup)
                        .flatMap(AppModel::pullDiffOf)
                        .filter(shown -> shown == diff)
                        .isPresent();
    }

    /** The commit a diff of the pull request shows: one of its commits, or its head. */
    private String reviewedSha(PullPopup.Diff diff) {
        return diff.commit()
                .map(Commit::sha)
                .or(() -> state.open().work().pull().orElseThrow().head().map(PullRequest::headSha))
                .orElse("");
    }

    /**
     * The comments of the user's review, on the pull request's screen and in its whole diff, which shows them: they
     * change here only.
     */
    private void setPending(List<PendingComment> value) {
        updatePull(pull -> pull.withPending(value));
        updateDiff(
                diff -> diff.commit().isEmpty() && diff.threads().isPresent(),
                diff -> keepingCursor(
                        diff, diff.withThreads(diff.threads().orElseThrow().withPending(value))));
    }

    /** Delete on a comment of the user's review: it was never sent, so it goes at once, and nothing asks GitHub. */
    private Effect dropPending(PendingComment draft) {
        List<PendingComment> kept = state.open().work().pull().orElseThrow().pending().stream()
                .filter(other -> other.key() != draft.key())
                .toList();
        setPending(kept);
        updatePull(pull -> pull.withNote(Optional.of(new Note(true, "Dropped a comment of your review."))));
        return Effect.NONE;
    }

    /**
     * The keys while a thread is proposed to be resolved or unresolved: Enter does it, Esc keeps it. Nothing else runs
     * meanwhile, and nothing at all while GitHub is asked.
     */
    private Effect resolutionCommand(
            PullPopup.Diff diff,
            PullPopup.ReviewThreads.Resolution resolution,
            Command command,
            Function<PullPopup.Diff, Effect> set) {
        PullPopup.ReviewThreads threads = diff.threads().orElseThrow();
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (resolution.running().isPresent()) {
            return Effect.NONE;
        }
        return switch (command) {
            case OPEN -> {
                if (resolution.failure().isPresent()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                set.apply(diff.withThreads(threads.withResolution(Optional.of(new PullPopup.ReviewThreads.Resolution(
                        resolution.thread(), Optional.of(id), Optional.empty())))));
                yield new Effect.ResolveThread(id, resolution.thread().id(), resolution.resolves());
            }
            case CLOSE_OVERLAY -> set.apply(diff.withThreads(threads.withResolution(Optional.empty())));
            default -> Effect.NONE;
        };
    }

    private static Predicate<PullPopup.Diff> resolving(long requestId) {
        return diff -> diff.threads()
                .flatMap(PullPopup.ReviewThreads::resolution)
                .flatMap(PullPopup.ReviewThreads.Resolution::running)
                .filter(id -> id == requestId)
                .isPresent();
    }

    /** GitHub resolved or unresolved the thread: the threads are read again, the cursor staying on its line. */
    public Effect onThreadResolved(long requestId) {
        if (state.open() == null
                || state.open()
                        .work()
                        .pull()
                        .flatMap(PullScreen::popup)
                        .flatMap(AppModel::pullDiffOf)
                        .filter(resolving(requestId))
                        .isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        updateDiff(
                resolving(requestId),
                diff -> diff.withThreads(diff.threads()
                        .orElseThrow()
                        .withResolution(Optional.empty())
                        .rereading(id)));
        // An unresolved thread can block the merge: the head says whether one still does
        return new Effect.Batch(List.of(
                loadPull(EnumSet.of(PullScreen.Part.HEAD)),
                new Effect.LoadReviewThreads(
                        id,
                        state.open().repo(),
                        state.open().work().pull().orElseThrow().number())));
    }

    /** GitHub refused: the confirmation says why, until Esc. */
    public void onThreadResolveRefused(long requestId, String message) {
        updateDiff(resolving(requestId), diff -> {
            PullPopup.ReviewThreads threads = diff.threads().orElseThrow();
            PullPopup.ReviewThreads.Resolution resolution = threads.resolution().orElseThrow();
            return diff.withThreads(threads.withResolution(Optional.of(new PullPopup.ReviewThreads.Resolution(
                    resolution.thread(), Optional.empty(), Optional.of(message)))));
        });
    }

    /**
     * The keys while a file is proposed to be marked as viewed or unmarked: Enter does it, Esc leaves it. Nothing else
     * runs meanwhile, and nothing at all while GitHub is asked.
     */
    private Effect viewedCommand(
            PullPopup.Diff diff,
            PullPopup.Viewed.Toggle toggle,
            Command command,
            Function<PullPopup.Diff, Effect> set) {
        PullPopup.Viewed viewed = diff.viewed().orElseThrow();
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (toggle.running().isPresent()) {
            return Effect.NONE;
        }
        return switch (command) {
            case OPEN -> {
                if (toggle.failure().isPresent() || viewed.files().isEmpty()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                set.apply(diff.withViewed(viewed.withToggle(Optional.of(new PullPopup.Viewed.Toggle(
                        toggle.path(), toggle.viewed(), Optional.of(id), Optional.empty())))));
                yield new Effect.MarkFileViewed(id, viewed.files().get().pullId(), toggle.path(), toggle.viewed());
            }
            case CLOSE_OVERLAY -> set.apply(diff.withViewed(viewed.withToggle(Optional.empty())));
            default -> Effect.NONE;
        };
    }

    private static Predicate<PullPopup.Diff> marking(long requestId) {
        return diff -> diff.viewed()
                .flatMap(PullPopup.Viewed::toggle)
                .flatMap(PullPopup.Viewed.Toggle::running)
                .filter(id -> id == requestId)
                .isPresent();
    }

    /**
     * GitHub marked the file: the diff says so at once. Nothing is read again, since only the user sees the mark and
     * nothing else changed.
     */
    public void onFileViewed(long requestId) {
        updateDiff(marking(requestId), diff -> {
            PullPopup.Viewed viewed = diff.viewed().orElseThrow();
            PullPopup.Viewed.Toggle toggle = viewed.toggle().orElseThrow();
            return keepingCursor(
                    diff,
                    diff.withViewed(viewed.with(viewed.files().orElseThrow().with(toggle.path(), toggle.viewed()))
                            .withToggle(Optional.empty())));
        });
    }

    /** GitHub refused: the confirmation says why, until Esc. */
    public void onFileViewedRefused(long requestId, String message) {
        updateDiff(marking(requestId), diff -> {
            PullPopup.Viewed viewed = diff.viewed().orElseThrow();
            PullPopup.Viewed.Toggle toggle = viewed.toggle().orElseThrow();
            return diff.withViewed(viewed.withToggle(Optional.of(new PullPopup.Viewed.Toggle(
                    toggle.path(), toggle.viewed(), Optional.empty(), Optional.of(message)))));
        });
    }

    /** Which files the user marked as viewed, for the diff that asked, the cursor staying on its row. */
    public void onViewedFiles(long requestId, ViewedFiles files) {
        updateDiff(
                diff -> diff.viewed()
                        .filter(read -> read.requestId() == requestId)
                        .isPresent(),
                diff -> keepingCursor(
                        diff, diff.withViewed(diff.viewed().orElseThrow().with(files))));
    }

    public void onViewedFilesFailure(long requestId, String message) {
        updateDiff(
                diff -> diff.viewed()
                        .filter(read -> read.requestId() == requestId)
                        .isPresent(),
                diff -> diff.withViewed(diff.viewed().orElseThrow().failed(message)));
    }

    /**
     * {@code w}: the review popup, over the diff it was opened from or over the pull request's screen. It starts with
     * the event that fits: a comment.
     */
    private Effect openReview(Optional<PullPopup> back) {
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (pull.head().isEmpty() || waitsForComment()) {
            return Effect.NONE;
        }
        updatePull(current -> current.withProposed(Optional.empty()).withNote(Optional.empty()));
        return setPopup(PullPopup.Review.of(back));
    }

    /**
     * The review popup: the keys edit the summary, Tab picks the event, Ctrl+S proposes it and Enter in the confirmation
     * sends it. Esc with text asks once, then goes back where it came from; the pending comments stay either way.
     */
    private Effect reviewCommand(PullPopup.Review review, Command command) {
        if (review.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (review.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> submitReview(review);
                case CLOSE_OVERLAY -> setPopup(review.withProposed(false));
                default -> Effect.NONE;
            };
        }
        Optional<Effect> picked = completionKey(review, command, this::completingEdited);
        if (picked.isPresent()) {
            return picked.get();
        }
        int width = AppView.bodyTextWidth(this.width);
        int page = Math.max(1, AppView.readerRows(height) - 1);
        TextEdit edit = review.edit();
        TextEdit next = edited(edit, command, width, page);
        if (next != null) {
            return completingEdited(review.with(next));
        }
        List<PendingComment> pending = state.open().work().pull().orElseThrow().pending();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case NEXT_TAB, PREVIOUS_TAB -> setPopup(review.toggled());
            case SAVE ->
                setPopup(reviewRefusal(review, pending)
                        .map(review::withNote)
                        .orElseGet(() -> review.withProposed(true)));
            case CLOSE_OVERLAY ->
                review.text().isPresent() && !review.discarding()
                        ? setPopup(review.askingToDiscard())
                        : setPopup(review.back());
            default -> Effect.NONE;
        };
    }

    /** Why the review cannot be sent as it is, as GitHub would refuse it. */
    static Optional<String> reviewRefusal(PullPopup.Review review, List<PendingComment> pending) {
        return switch (review.event()) {
            case REQUEST_CHANGES ->
                review.text().isEmpty()
                        ? Optional.of("Requesting changes needs a summary: say what to change")
                        : Optional.empty();
            case COMMENT ->
                review.text().isEmpty() && pending.isEmpty()
                        ? Optional.of("Nothing to send: write a summary or comment on lines of the diff")
                        : Optional.empty();
            case APPROVE -> Optional.empty();
        };
    }

    /** Enter in the confirmation of the review: the only place one is sent, with every pending comment. */
    private Effect submitReview(PullPopup.Review review) {
        PullScreen pull = state.open().work().pull().orElseThrow();
        Optional<String> commitId = pull.pending().stream()
                .map(PendingComment::commitId)
                .findFirst()
                .or(() -> pull.head().map(PullRequest::headSha));
        if (commitId.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setPopup(review.started(id));
        return new Effect.SubmitReview(
                id,
                state.open().repo(),
                pull.number(),
                commitId.get(),
                review.event(),
                review.text().orElse(""),
                pull.pending().stream()
                        .map(draft -> new PullClient.DraftComment(draft.at(), draft.body()))
                        .toList());
    }

    private Optional<PullPopup.Review> submitting(long requestId) {
        return Optional.ofNullable(state.open())
                .flatMap(open -> open.work().pull())
                .flatMap(PullScreen::popup)
                .filter(PullPopup.Review.class::isInstance)
                .map(PullPopup.Review.class::cast)
                .filter(review -> review.running().filter(id -> id == requestId).isPresent());
    }

    /**
     * GitHub made the review: its pending comments are gone from here, the popup goes back where it came from, and the
     * reviews, the conversation and the threads are read again. On the dashboard it leaves the review requests.
     */
    public Effect onReviewSubmitted(long requestId) {
        Optional<PullPopup.Review> review = submitting(requestId);
        if (review.isEmpty()) {
            return Effect.NONE;
        }
        PullScreen pull = state.open().work().pull().orElseThrow();
        setPopup(review.get().back());
        Optional<Long> reading = review.get()
                .back()
                .flatMap(AppModel::pullDiffOf)
                .flatMap(PullPopup.Diff::threads)
                .map(PullPopup.ReviewThreads::requestId);
        // A diff read again keeps the sent comments under their lines until they come back as threads
        if (reading.isPresent()) {
            updatePull(current -> current.withPending(List.of()));
        } else {
            setPending(List.of());
        }
        updatePull(current -> current.withNote(Optional.of(
                new Note(true, "Review sent: " + review.get().event().words() + "."))));
        RepoRef repo = state.open().repo();
        boolean requested = state.dashboard().allRows(Dashboard.Group.REVIEW).stream()
                .anyMatch(item -> item.number() == pull.number() && item.repo().equals(repo));
        // An approval joins the reviewed tile, as the key a does; any review answers the request for one
        if (requested || review.get().event() == ReviewEvent.APPROVE) {
            setDashboard(changedOnDashboard(state.dashboard(), repo, pull.number(), PullOperation.APPROVE));
        }
        List<Effect> effects = new ArrayList<>();
        effects.add(loadPull(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.COMMENTS, PullScreen.Part.REVIEWS)));
        if (reading.isPresent()) {
            long id = nextId();
            updateDiff(
                    diff -> diff.threads()
                            .filter(threads -> threads.requestId() == reading.get())
                            .isPresent(),
                    diff -> diff.withThreads(diff.threads().orElseThrow().rereading(id)));
            effects.add(new Effect.LoadReviewThreads(id, repo, pull.number()));
        }
        // The lists show the review decision
        effects.add(loadWork());
        return new Effect.Batch(effects);
    }

    /** GitHub refused the review: the popup stays with the reason, its text and the pending comments kept. */
    public void onReviewRefused(long requestId, String message) {
        submitting(requestId).ifPresent(review -> setPopup(review.withNote(message)));
    }

    /** The diff a popup of the pull request shows: the whole diff, or the diff of one of its commits. */
    static Optional<PullPopup.Diff> pullDiffOf(PullPopup popup) {
        return switch (popup) {
            case PullPopup.Diff diff -> Optional.of(diff);
            case PullPopup.Commits commits -> commits.diff();
            default -> Optional.empty();
        };
    }

    /** {@code e} on one of the user's own review comments: its text, ready to change. */
    private Effect editReview(PullPopup.Diff diff, ReviewThread.Note note) {
        PullScreen pull = state.open().work().pull().orElseThrow();
        String commitId = diff.commit()
                .map(Commit::sha)
                .or(() -> pull.head().map(PullRequest::headSha))
                .orElse("");
        return setPopup(PullPopup.ReviewCompose.editing(pull.popup().orElseThrow(), commitId, note));
    }

    /**
     * The keys while a review comment is proposed for deletion: Enter deletes it, Esc keeps it. Nothing else runs
     * meanwhile, and nothing at all while GitHub is asked.
     */
    private Effect reviewDeletionCommand(
            PullPopup.Diff diff,
            PullPopup.ReviewThreads.Deletion deletion,
            Command command,
            Function<PullPopup.Diff, Effect> set) {
        PullPopup.ReviewThreads threads = diff.threads().orElseThrow();
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (deletion.running().isPresent()) {
            return Effect.NONE;
        }
        return switch (command) {
            case OPEN -> {
                if (deletion.failure().isPresent()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                set.apply(diff.withThreads(threads.withDeletion(Optional.of(
                        new PullPopup.ReviewThreads.Deletion(deletion.note(), Optional.of(id), Optional.empty())))));
                yield new Effect.DeleteReviewComment(
                        id, state.open().repo(), deletion.note().id());
            }
            case CLOSE_OVERLAY -> set.apply(diff.withThreads(threads.withDeletion(Optional.empty())));
            default -> Effect.NONE;
        };
    }

    private static Predicate<PullPopup.Diff> removing(long requestId) {
        return diff -> diff.threads()
                .flatMap(PullPopup.ReviewThreads::deletion)
                .flatMap(PullPopup.ReviewThreads.Deletion::running)
                .filter(id -> id == requestId)
                .isPresent();
    }

    /** GitHub deleted the review comment: the threads are read again, the cursor staying where it can. */
    public Effect onReviewCommentDeleted(long requestId) {
        if (state.open() == null
                || state.open()
                        .work()
                        .pull()
                        .flatMap(PullScreen::popup)
                        .flatMap(AppModel::pullDiffOf)
                        .filter(removing(requestId))
                        .isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        updateDiff(
                removing(requestId),
                diff -> diff.withThreads(diff.threads().orElseThrow().rereading(id)));
        return new Effect.Batch(List.of(
                reviewChanged(),
                new Effect.LoadReviewThreads(
                        id,
                        state.open().repo(),
                        state.open().work().pull().orElseThrow().number())));
    }

    /** GitHub refused: the confirmation says why, until Esc. */
    public void onReviewCommentDeleteRefused(long requestId, String message) {
        updateDiff(removing(requestId), diff -> {
            PullPopup.ReviewThreads threads = diff.threads().orElseThrow();
            PullPopup.ReviewThreads.Deletion deletion = threads.deletion().orElseThrow();
            return diff.withThreads(threads.withDeletion(Optional.of(
                    new PullPopup.ReviewThreads.Deletion(deletion.note(), Optional.empty(), Optional.of(message)))));
        });
    }

    /**
     * The keys while a comment of the commit is proposed for deletion: Enter deletes it, Esc keeps it. Nothing else
     * runs meanwhile, and nothing at all while GitHub is asked.
     */
    private Effect deletionCommand(
            PullPopup.Diff diff,
            PullPopup.CommitComments.Deletion deletion,
            Command command,
            Function<PullPopup.Diff, Effect> set) {
        PullPopup.CommitComments comments = diff.comments().orElseThrow();
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (deletion.running().isPresent()) {
            return Effect.NONE;
        }
        return switch (command) {
            case OPEN -> {
                if (deletion.failure().isPresent()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                set.apply(diff.withComments(comments.withDeletion(Optional.of(new PullPopup.CommitComments.Deletion(
                        deletion.comment(), Optional.of(id), Optional.empty())))));
                yield new Effect.DeleteCommitComment(
                        id, state.open().repo(), deletion.comment().id());
            }
            case CLOSE_OVERLAY -> set.apply(diff.withComments(comments.withDeletion(Optional.empty())));
            default -> Effect.NONE;
        };
    }

    private static Predicate<PullPopup.Diff> deleting(long requestId) {
        return diff -> diff.comments()
                .flatMap(PullPopup.CommitComments::deletion)
                .flatMap(PullPopup.CommitComments.Deletion::running)
                .filter(id -> id == requestId)
                .isPresent();
    }

    /** GitHub deleted the comment: the commit's comments are read again, the cursor staying where it can. */
    public Effect onCommitCommentDeleted(long requestId) {
        if (state.open() == null) {
            return Effect.NONE;
        }
        Optional<PullPopup.Diff> shown =
                state.open().work().popup().flatMap(AppModel::commitDiffOf).filter(deleting(requestId));
        if (shown.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        updateDiff(
                deleting(requestId),
                diff -> diff.withComments(diff.comments().orElseThrow().rereading(id)));
        return new Effect.LoadCommitComments(
                id, state.open().repo(), shown.get().commit().orElseThrow().sha());
    }

    /** GitHub refused: the confirmation says why, until Esc. */
    public void onCommitCommentDeleteRefused(long requestId, String message) {
        updateDiff(deleting(requestId), diff -> {
            PullPopup.CommitComments comments = diff.comments().orElseThrow();
            PullPopup.CommitComments.Deletion deletion = comments.deletion().orElseThrow();
            return diff.withComments(comments.withDeletion(Optional.of(new PullPopup.CommitComments.Deletion(
                    deletion.comment(), Optional.empty(), Optional.of(message)))));
        });
    }

    /**
     * {@code c} in the diff of a commit: a comment on the line under the cursor, or, with a range marked, on its last
     * line, since a commit comment takes one; on the whole commit when the cursor is on no line.
     */
    private Effect composeOnCommit(PullPopup.Diff diff, DiffText.Layout layout) {
        Optional<DiffText.Lines> lines = layout.lines(diff.cursor(), diff.mark());
        Optional<DiffText.Anchor> line = lines.map(DiffText.Lines::end)
                .or(() -> diff.mark().isPresent() ? layout.anchorAt(diff.cursor()) : Optional.empty());
        RepoPopup back = state.open().work().popup().orElseThrow();
        return setRepoPopup(RepoPopup.CommitCompose.of(
                back,
                diff.commit().orElseThrow(),
                line,
                diff.mark().isPresent() && lines.filter(DiffText.Lines::single).isEmpty()));
    }

    /**
     * {@code c} in the diff of a pull request: a review comment on the line under the cursor, or on the range marked.
     * It goes on the diff at the head of the pull request, or at the commit shown.
     */
    private Effect composeReview(PullPopup.Diff diff, DiffText.Layout layout) {
        Optional<DiffText.Lines> lines = layout.lines(diff.cursor(), diff.mark());
        PullScreen pull = state.open().work().pull().orElseThrow();
        Optional<String> commitId =
                diff.commit().map(Commit::sha).or(() -> pull.head().map(PullRequest::headSha));
        if (lines.isEmpty() || commitId.isEmpty()) {
            return Effect.NONE;
        }
        // A comment goes to the review only from the whole diff, at the head: GitHub places a review's comments
        // on the lines of one commit
        boolean reviewable = diff.commit().isEmpty()
                && pull.pending().stream().allMatch(draft -> draft.commitId().equals(commitId.get()));
        return setPopup(PullPopup.ReviewCompose.of(
                pull.popup().orElseThrow(),
                commitId.get(),
                lines.get(),
                reviewable,
                !pull.pending().isEmpty()));
    }

    /**
     * A review comment on lines of the diff: the keys edit it, Ctrl+S proposes it, Enter in the confirmation posts it.
     * Esc with text asks once, then goes back to the diff as it was.
     */
    private Effect reviewComposeCommand(PullPopup.ReviewCompose compose, Command command) {
        if (compose.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (compose.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> postReviewComment(compose);
                case CLOSE_OVERLAY -> setPopup(compose.withProposed(false));
                default -> Effect.NONE;
            };
        }
        Optional<Effect> picked = completionKey(compose, command, this::completingEdited);
        if (picked.isPresent()) {
            return picked.get();
        }
        int width = AppView.bodyTextWidth(this.width);
        int page = Math.max(1, AppView.readerRows(height) - 1);
        TextEdit edit = compose.edit();
        TextEdit next = edited(edit, command, width, page);
        if (next != null) {
            return completingEdited(compose.with(next));
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case NEXT_TAB, PREVIOUS_TAB -> setPopup(compose.toggled());
            case SAVE -> {
                if (compose.text().isEmpty()) {
                    yield setPopup(compose.withNote(
                            compose.editing().isPresent() || compose.amending().isPresent()
                                    ? "A comment cannot be empty: Delete in the diff deletes it"
                                    : "Nothing to post: the comment is empty"));
                }
                if (compose.amending().isPresent() || compose.toReview()) {
                    yield keepForReview(compose);
                }
                yield compose.changed()
                        ? setPopup(compose.withProposed(true))
                        : setPopup(compose.withNote("Nothing changed"));
            }
            case CLOSE_OVERLAY ->
                compose.changed() && !compose.discarding()
                        ? setPopup(compose.askingToDiscard())
                        : setPopup(compose.back());
            default -> Effect.NONE;
        };
    }

    /**
     * Ctrl+S on a comment for the review: it joins the pending comments, or replaces the one edited, and the diff
     * shows it. Nothing is sent: {@code w} sends them with the review.
     */
    private Effect keepForReview(PullPopup.ReviewCompose compose) {
        List<PendingComment> pending =
                new ArrayList<>(state.open().work().pull().orElseThrow().pending());
        String text = compose.text().orElseThrow();
        if (compose.amending().isPresent()) {
            long key = compose.amending().get().key();
            pending.replaceAll(draft -> draft.key() == key ? draft.withBody(text) : draft);
        } else {
            pending.add(new PendingComment(
                    nextId(), compose.commitId(), compose.lines().orElseThrow(), text));
        }
        setPopup(compose.back());
        setPending(pending);
        updateDiff(
                diff -> diff.commit().isEmpty() && diff.threads().isPresent(),
                diff -> diff.marked(OptionalInt.empty()));
        int count = pending.size();
        updatePull(pull -> pull.withNote(Optional.of(
                new Note(true, (count == 1 ? "1 comment" : count + " comments") + " in your review: w sends it."))));
        return Effect.NONE;
    }

    /** Enter in the confirmation of a review comment: the only place one is posted. */
    private Effect postReviewComment(PullPopup.ReviewCompose compose) {
        long id = nextId();
        setPopup(compose.started(id));
        if (compose.replying().isPresent()) {
            return new Effect.ReplyToReview(
                    id,
                    state.open().repo(),
                    state.open().work().pull().orElseThrow().number(),
                    compose.replying().get().comments().getFirst().id(),
                    compose.text().orElseThrow());
        }
        if (compose.editing().isPresent()) {
            return new Effect.EditReviewComment(
                    id,
                    state.open().repo(),
                    compose.editing().get().id(),
                    compose.text().orElseThrow());
        }
        return new Effect.CommentOnPullDiff(
                id,
                state.open().repo(),
                state.open().work().pull().orElseThrow().number(),
                compose.commitId(),
                compose.at(),
                compose.text().orElseThrow());
    }

    /**
     * GitHub made the review comment: the diff comes back as it was, and the review threads are read again to show it.
     */
    public Effect onReviewCommented(long requestId) {
        OpenRepo open = state.open();
        if (open == null
                || !(open.work().pull().flatMap(PullScreen::popup).orElse(null)
                        instanceof PullPopup.ReviewCompose compose)
                || compose.running().filter(id -> id == requestId).isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setPopup(compose.back());
        Optional<PullPopup.Diff> shown = pullDiffOf(compose.back());
        Optional<Long> reading = shown.flatMap(PullPopup.Diff::threads).map(PullPopup.ReviewThreads::requestId);
        if (reading.isEmpty()) {
            return Effect.NONE;
        }
        updateDiff(
                diff -> diff.threads()
                        .filter(threads -> threads.requestId() == reading.get())
                        .isPresent(),
                diff -> diff.marked(OptionalInt.empty())
                        .withThreads(diff.threads().orElseThrow().rereading(id)));
        return new Effect.Batch(List.of(
                reviewChanged(),
                new Effect.LoadReviewThreads(
                        id, open.repo(), open.work().pull().orElseThrow().number())));
    }

    /**
     * The conversation behind the diff after a review comment changed: GitHub lists the comment there, under a review
     * of its own. A new thread can block the merge, which the head says.
     */
    private Effect reviewChanged() {
        return loadPull(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.COMMENTS, PullScreen.Part.REVIEWS));
    }

    /** GitHub refused the review comment: the composer stays, with the reason, so nothing typed is lost. */
    public void onReviewCommentRefused(long requestId, String message) {
        OpenRepo open = state.open();
        if (open != null
                && open.work().pull().flatMap(PullScreen::popup).orElse(null) instanceof PullPopup.ReviewCompose compose
                && compose.running().filter(id -> id == requestId).isPresent()) {
            setPopup(compose.withNote(message));
        }
    }

    /**
     * The comment on a commit: the keys edit it, Ctrl+S proposes it, Enter in the confirmation posts it. Esc with text
     * asks once, then goes back to the diff as it was.
     */
    private Effect commitComposeCommand(RepoPopup.CommitCompose compose, Command command) {
        if (compose.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (compose.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> postCommitComment(compose);
                case CLOSE_OVERLAY -> setRepoPopup(compose.withProposed(false));
                default -> Effect.NONE;
            };
        }
        int width = AppView.bodyTextWidth(this.width);
        int page = Math.max(1, AppView.readerRows(height) - 1);
        TextEdit edit = compose.edit();
        TextEdit next = edited(edit, command, width, page);
        if (next != null) {
            return setRepoPopup(compose.with(next));
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case SAVE -> {
                if (compose.text().isEmpty()) {
                    yield setRepoPopup(compose.withNote(
                            compose.editing().isPresent()
                                    ? "A comment cannot be empty: Delete in the diff deletes it"
                                    : "Nothing to post: the comment is empty"));
                }
                if (!compose.changed()) {
                    yield setRepoPopup(compose.withNote("Nothing changed"));
                }
                yield setRepoPopup(compose.withProposed(true));
            }
            case CLOSE_OVERLAY ->
                compose.changed() && !compose.discarding()
                        ? setRepoPopup(compose.askingToDiscard())
                        : setRepoPopup(compose.back());
            default -> Effect.NONE;
        };
    }

    /** Enter in the confirmation of a comment on a commit: the only place one is posted. */
    private Effect postCommitComment(RepoPopup.CommitCompose compose) {
        long id = nextId();
        setRepoPopup(compose.started(id));
        if (compose.editing().isPresent()) {
            return new Effect.EditCommitComment(
                    id,
                    state.open().repo(),
                    compose.editing().get().id(),
                    compose.text().orElseThrow());
        }
        return new Effect.CommentOnCommit(
                id,
                state.open().repo(),
                compose.commit().sha(),
                compose.text().orElseThrow(),
                compose.line().map(at -> new CommitComment.Place(at.path(), at.position(), at.line())));
    }

    /** GitHub made the comment: the diff comes back as it was, and its comments are read again to show it. */
    public Effect onCommitCommented(long requestId) {
        OpenRepo open = state.open();
        if (open == null
                || !(open.work().popup().orElse(null) instanceof RepoPopup.CommitCompose compose)
                || compose.running().filter(id -> id == requestId).isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setRepoPopup(compose.back());
        Optional<PullPopup.Diff> shown = commitDiffOf(compose.back());
        if (shown.isEmpty() || shown.get().comments().isEmpty()) {
            return Effect.NONE;
        }
        long reading = shown.get().comments().get().requestId();
        updateDiff(
                diff -> diff.comments()
                        .filter(comments -> comments.requestId() == reading)
                        .isPresent(),
                diff -> diff.marked(OptionalInt.empty())
                        .withComments(diff.comments().orElseThrow().rereading(id)));
        return new Effect.LoadCommitComments(id, open.repo(), compose.commit().sha());
    }

    /** GitHub refused the comment: the composer stays, with the reason, so nothing typed is lost. */
    public void onCommitCommentRefused(long requestId, String message) {
        OpenRepo open = state.open();
        if (open != null
                && open.work().popup().orElse(null) instanceof RepoPopup.CommitCompose compose
                && compose.running().filter(id -> id == requestId).isPresent()) {
            setRepoPopup(compose.withNote(message));
        }
    }

    /** The diff of a commit a repository popup holds: in the history, a comparison or the blame. */
    static Optional<PullPopup.Diff> commitDiffOf(RepoPopup popup) {
        return switch (popup) {
            case RepoPopup.History history -> history.commits().diff();
            case RepoPopup.Compare compare -> compare.commits().diff();
            case RepoPopup.File file -> file.blaming().flatMap(RepoPopup.Blaming::diff);
            default -> Optional.empty();
        };
    }

    /** The review threads of a pull request, for the diff that asked for them, the cursor staying on its line. */
    public void onReviewThreads(long requestId, List<ReviewThread> threads) {
        recountCommits(requestId, threads);
        updateDiff(
                diff -> diff.threads()
                        .filter(read -> read.requestId() == requestId)
                        .isPresent(),
                diff -> keepingCursor(
                        diff,
                        diff.withThreads(
                                pendingOfPull(diff, diff.threads().orElseThrow().with(threads)))));
    }

    /**
     * The whole diff takes the review's pending comments from the pull request once its threads are read again: sent
     * ones stayed under their lines until then.
     */
    private PullPopup.ReviewThreads pendingOfPull(PullPopup.Diff diff, PullPopup.ReviewThreads threads) {
        return diff.commit().isEmpty()
                ? threads.withPending(state.open().work().pull().orElseThrow().pending())
                : threads;
    }

    /**
     * The commits of the pull request count the review comments again: with the threads they read, or with those a
     * commit's diff over them read again after a change.
     */
    private void recountCommits(long requestId, List<ReviewThread> threads) {
        updatePullPopup(popup -> {
            if (!(popup instanceof PullPopup.Commits commits)
                    || commits.threads().isEmpty()) {
                return popup;
            }
            boolean asked = Stream.concat(
                            commits.threads().stream(), commits.diff().flatMap(PullPopup.Diff::threads).stream())
                    .anyMatch(read -> read.requestId() == requestId);
            return asked ? commits.withThreads(commits.threads().get().with(threads)) : popup;
        });
    }

    public void onReviewThreadsFailure(long requestId, String message) {
        updateDiff(
                diff -> diff.threads()
                        .filter(read -> read.requestId() == requestId)
                        .isPresent(),
                diff -> keepingCursor(
                        diff,
                        diff.withThreads(
                                pendingOfPull(diff, diff.threads().orElseThrow().failed(message)))));
    }

    /**
     * The comments of a commit, for the diff that asked for them, the cursor staying on its line. The list of commits
     * under the diff counts them again, as one may have been added or deleted since it was read.
     */
    public void onCommitComments(long requestId, List<CommitComment> comments) {
        Predicate<PullPopup.Diff> asked = diff ->
                diff.comments().filter(read -> read.requestId() == requestId).isPresent();
        Optional<String> sha = state.open() == null
                ? Optional.empty()
                : state.open()
                        .work()
                        .popup()
                        .map(RepoPopup::behind)
                        .flatMap(AppModel::commitDiffOf)
                        .filter(asked)
                        .flatMap(PullPopup.Diff::commit)
                        .map(Commit::sha);
        updateDiff(
                asked,
                diff -> keepingCursor(
                        diff, diff.withComments(diff.comments().orElseThrow().with(comments))));
        sha.ifPresent(commit -> recount(commit, comments.size()));
    }

    /** The commit {@code sha} in the history or the comparison shown, with {@code count} comments. */
    private void recount(String sha, int count) {
        updateRepoPopup(popup -> switch (popup) {
            case RepoPopup.History history -> history.counted(sha, count);
            case RepoPopup.Compare compare -> compare.with(compare.commits().counted(sha, count));
            default -> popup;
        });
    }

    public void onCommitCommentsFailure(long requestId, String message) {
        updateDiff(
                diff -> diff.comments()
                        .filter(read -> read.requestId() == requestId)
                        .isPresent(),
                diff -> keepingCursor(
                        diff, diff.withComments(diff.comments().orElseThrow().failed(message))));
    }

    /**
     * {@code after} with its cursor and mark on the lines they were on in {@code before}: comments shown above them move
     * their rows.
     */
    private PullPopup.Diff keepingCursor(PullPopup.Diff before, PullPopup.Diff after) {
        if (before.files().isEmpty()) {
            return after;
        }
        int textWidth = AppView.readerTextWidth(width);
        DiffText.Layout old = DiffText.layout(before, textWidth, true);
        DiffText.Layout now = DiffText.layout(after, textWidth, true);
        int cursor = sameRow(old, now, before.cursor());
        OptionalInt mark = before.mark().isPresent()
                ? OptionalInt.of(sameRow(old, now, before.mark().getAsInt()))
                : OptionalInt.empty();
        return after.placed(
                cursor, mark, AppView.diffRows(height, after), now.rows().size());
    }

    /**
     * The row of {@code now} that shows what row {@code row} of {@code old} shows: the same line of a patch, the same
     * file's header, or, for a row before the first file, the same distance from it.
     */
    private static int sameRow(DiffText.Layout old, DiffText.Layout now, int row) {
        Optional<DiffText.Anchor> anchor = old.anchorAt(row);
        if (anchor.isPresent()) {
            int found = now.anchors().indexOf(anchor);
            if (found >= 0) {
                return found;
            }
        }
        int file = old.fileStarts().indexOf(row);
        if (file >= 0 && file < now.fileStarts().size()) {
            return now.fileStarts().get(file);
        }
        int firstOld = old.fileStarts().isEmpty() ? 0 : old.fileStarts().getFirst();
        int firstNow = now.fileStarts().isEmpty() ? 0 : now.fileStarts().getFirst();
        int shifted = row + firstNow - firstOld;
        return Math.max(0, shifted);
    }

    /**
     * {@code url}, pointed at the lines under the cursor of {@code diff}, or at its range: GitHub's diff pages scroll to
     * them and highlight them. Left as it is when the cursor is on no line of a patch.
     */
    private String atLines(String url, PullPopup.Diff diff, boolean onGitHub) {
        return url
                + DiffText.layout(diff, AppView.readerTextWidth(width), onGitHub)
                        .lines(diff.cursor(), diff.mark())
                        .map(DiffText.Lines::fragment)
                        .orElse("");
    }

    /** The commits popup: Enter opens the diff of the commit under the cursor, Tab goes back to the whole diff. */
    private Effect commitsCommand(PullPopup.Commits commits, Command command) {
        if (commits.diff().isPresent()) {
            return diffCommand(
                    commits.diff().get(),
                    command,
                    true,
                    diff -> setPopup(commits.withDiff(Optional.of(diff))),
                    () -> setPopup(commits.withDiff(Optional.empty())));
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(commits.moved(-1));
            case MOVE_DOWN -> setPopup(commits.moved(1));
            case PAGE_UP -> setPopup(commits.moved(-DEFAULT_PAGE_ROWS));
            case PAGE_DOWN -> setPopup(commits.moved(DEFAULT_PAGE_ROWS));
            case COPY_SHA -> copySha(commits.chosen());
            case HOME -> setPopup(commits.moved(-FAR));
            case END -> setPopup(commits.moved(FAR));
            case OPEN ->
                commits.chosen()
                        .map(commit -> {
                            long id = nextId();
                            long threads = nextId();
                            long checks = nextId();
                            setPopup(commits.withDiff(Optional.of(PullPopup.Diff.loading(id, commit)
                                    .withThreads(PullPopup.ReviewThreads.reading(
                                            threads, state.picker().login()))
                                    .withAbout(PullPopup.About.reading(checks)))));
                            RepoRef repo = state.open().repo();
                            return (Effect) new Effect.Batch(List.of(
                                    new Effect.LoadCommitDiff(id, repo, commit.sha()),
                                    new Effect.LoadCommitChecks(checks, repo, commit.sha()),
                                    new Effect.LoadReviewThreads(
                                            threads,
                                            repo,
                                            state.open()
                                                    .work()
                                                    .pull()
                                                    .orElseThrow()
                                                    .number())));
                        })
                        .orElse(Effect.NONE);
            case OPEN_BROWSER ->
                pullUrl()
                        .<Effect>map(url -> new Effect.OpenUrl(commits.chosen()
                                .map(commit -> url + "/commits/" + commit.sha())
                                .orElse(url + "/commits")))
                        .orElse(Effect.NONE);
            case NEXT_TAB, PREVIOUS_TAB -> openDiff();
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /**
     * The key J: the one agent session on the item, or the one linked or mentioned item in this repository, opens at
     * once; several, or one elsewhere, open the list to choose from. Nothing changes on GitHub.
     */
    private Effect openLinked() {
        DetailScreen detail = state.open().work().detail().orElseThrow();
        if (detail.proposed().isPresent()) {
            return Effect.NONE;
        }
        if (detail.running().isPresent()) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        RepoRef repo = state.open().repo();
        List<Long> sessions = sessionIds(
                agents.state().sessions(repo, detail),
                new ItemRef(repo, detail.number()),
                detail.linked().orElse(List.of()));
        Optional<List<Linked>> linked = detail.reachable();
        var links = detail.conversation().stream()
                .flatMap(comment ->
                        CommentText.links(CommentText.layout(
                                        comment.body(), 120, state.open().textLinks()))
                                .stream())
                .toList();
        var others = TextLinks.pagesAndPeople(links, true);
        List<LinkedBranch> branches = detail.branches();
        if (!branches.isEmpty()) {
            return setPopup(
                    new PullPopup.Links(sessions, linked.orElse(List.of()), branches, others, 0, Optional.empty()));
        }
        if (others.size() == 1 && sessions.isEmpty() && linked.orElse(List.of()).isEmpty())
            return openTextLink(others.getFirst());
        if (others.isEmpty() && linked.isEmpty() && sessions.isEmpty()) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(unreadLinks(detail)))));
            return Effect.NONE;
        }
        List<Linked> items = linked.orElse(List.of());
        if (others.isEmpty() && linked.isPresent() && items.isEmpty() && sessions.size() == 1) {
            return showSession(sessions.getFirst());
        }
        if (others.isEmpty() && items.isEmpty() && sessions.isEmpty()) {
            updateDetail(current ->
                    current.withNote(Optional.of(Note.info("No linked issues, pull requests or mentioned users"))));
            return Effect.NONE;
        }
        if (others.isEmpty() && sessions.isEmpty() && items.size() == 1) {
            return follow(items.getFirst());
        }
        return setPopup(new PullPopup.Links(
                sessions,
                items,
                List.of(),
                others,
                0,
                linked.isPresent() ? Optional.empty() : Optional.of(unreadLinks(detail))));
    }

    /** Why the linked items of {@code detail} are not in. */
    private static String unreadLinks(DetailScreen detail) {
        String part = detail instanceof PullScreen ? "the linked issues" : "the linked issues and pull requests";
        Optional<String> failure = detail instanceof PullScreen pull
                ? pull.failure(PullScreen.Part.LINKED)
                : ((IssueScreen) detail).failure(IssueScreen.Part.LINKED);
        return failure.map(message -> "Cannot read " + part + ": " + message).orElse("Still asking GitHub for " + part);
    }

    /** The list J opened on the sessions alone gets the linked items, or why they could not be read. */
    private void fillLinks() {
        Optional<DetailScreen> detail =
                Optional.ofNullable(state.open()).flatMap(open -> open.work().detail());
        if (detail.isPresent()
                && detail.get().popup().orElse(null) instanceof PullPopup.Links links
                && links.unread().isPresent()) {
            Optional<List<Linked>> linked = detail.get().reachable();
            setPopup(links.withItems(
                    linked.orElse(List.of()),
                    detail.get().branches(),
                    linked.isPresent() ? Optional.empty() : Optional.of(unreadLinks(detail.get()))));
        }
    }

    /** {@code found}, then the Write tasks whose answers name {@code item}, then Copilot's tasks on GitHub, each once. */
    private List<Long> sessionIds(List<AgentQuestion> found, ItemRef item, List<Linked> linked) {
        return Stream.of(found, agents.state().naming(item), agents.state().cloudTasks(item, linked))
                .flatMap(List::stream)
                .map(AgentRow::id)
                .distinct()
                .toList();
    }

    /** The answer of a session over the item it works on: Esc closes it, and J there goes back to the item too. */
    private Effect showSession(long id) {
        Optional<CloudRow> task = agents.state().cloud().row(id);
        if (task.isPresent()) {
            return agents.showCloud(task.get());
        }
        Optional<AgentQuestion> run = agents.state().run(id).filter(found -> !found.closing());
        if (run.isEmpty()) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused("This agent session was removed"))));
            return Effect.NONE;
        }
        return agents.showRun(run.get());
    }

    /**
     * J on the pull requests or issues tab: the session on the item under the cursor. With several, the item opens with
     * the list to choose from.
     */
    private Effect openListedSession() {
        if (state.helpVisible()
                || !(repoIssueList() || repoPullList())
                || state.open().work().bulk().proposed().isPresent()) {
            return Effect.NONE;
        }
        Optional<WorkItem> selected = listSelected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        ItemRef item = new ItemRef(selected.get().repo(), selected.get().number());
        List<Long> sessions = sessionIds(agents.state().sessions(selected.get()), item, List.of());
        if (sessions.isEmpty()) {
            return refuseRepoBulk("No agent session is on #" + item.number());
        }
        if (sessions.size() == 1) {
            return showSession(sessions.getFirst());
        }
        Effect read = repoPullList() ? openPull() : openIssue();
        setPopup(new PullPopup.Links(
                sessions,
                List.of(),
                0,
                Optional.of(unreadLinks(state.open().work().detail().orElseThrow()))));
        return read;
    }

    /**
     * The key K: an issue's parent, sub-issues and dependencies, or the issues a pull request closes, once GitHub has
     * listed them.
     */
    private Effect openRelations() {
        DetailScreen detail = state.open().work().detail().orElseThrow();
        if (detail.linked().isEmpty()) {
            Optional<String> failure = detail instanceof PullScreen pull
                    ? pull.failure(PullScreen.Part.LINKED)
                    : ((IssueScreen) detail).failure(IssueScreen.Part.LINKED);
            String reason = failure.map(message -> "Cannot read the linked issues: " + message)
                    .orElse("Still asking GitHub for the linked issues");
            updateDetail(current -> current.withNote(Optional.of(Note.refused(reason))));
            return Effect.NONE;
        }
        return openEditor(_ -> {
            setReader(Optional.empty());
            return setPopup(PullPopup.Relations.of());
        });
    }

    /**
     * The relationships popup: Delete proposes removing the row under the cursor, a opens the add form, Enter opens the
     * row's issue as J does. In the add form, Tab picks the relation, typing filters the issues and Enter proposes the
     * one under the cursor. The popup waits behind the confirmation.
     */
    private Effect relationsCommand(PullPopup.Relations relations, Command command) {
        DetailScreen detail = state.open().work().detail().orElseThrow();
        List<Linked> rows = PullPopup.Relations.rows(detail.linked());
        if (relations.add().isPresent()) {
            return addRelationCommand(relations, relations.add().get(), detail, rows, command);
        }
        int size = rows.size();
        Optional<Linked> chosen =
                rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(relations.clampedCursor(size)));
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(relations.moved(-1, size));
            case MOVE_DOWN -> setPopup(relations.moved(1, size));
            case HOME, PAGE_UP -> setPopup(relations.moved(-FAR, size));
            case END, PAGE_DOWN -> setPopup(relations.moved(FAR, size));
            case APPROVE ->
                setPopup(relations.withAdd(Optional.of(
                        detail instanceof PullScreen
                                ? PullPopup.Relations.Add.closing()
                                : PullPopup.Relations.Add.of())));
            case DELETE, BACKSPACE ->
                chosen.map(row -> proposeRelation(
                                relations, new PullChange.Relate(state.open().repo(), false, row, Optional.empty())))
                        .orElse(Effect.NONE);
            case OPEN -> chosen.map(this::follow).orElse(Effect.NONE);
            case OPEN_BROWSER ->
                chosen.map(Linked::url)
                        .filter(url -> !url.isBlank())
                        .<Effect>map(Effect.OpenUrl::new)
                        .orElse(Effect.NONE);
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    private Effect addRelationCommand(
            PullPopup.Relations relations,
            PullPopup.Relations.Add add,
            DetailScreen detail,
            List<Linked> rows,
            Command command) {
        List<Linked> candidates = relationCandidates(add, detail, rows);
        PullPopup.Title query = add.query();
        return switch (command) {
            case CLOSE_OVERLAY -> setPopup(relations.withAdd(Optional.empty()));
            case NEXT_TAB -> setAdd(relations, add.switched(1));
            case PREVIOUS_TAB -> setAdd(relations, add.switched(-1));
            case MOVE_UP -> setAdd(relations, add.moved(-1, candidates.size()));
            case MOVE_DOWN -> setAdd(relations, add.moved(1, candidates.size()));
            case PAGE_UP -> setAdd(relations, add.moved(-FAR, candidates.size()));
            case PAGE_DOWN -> setAdd(relations, add.moved(FAR, candidates.size()));
            case FOLD -> setAdd(relations, add.withQuery(query.left()));
            case UNFOLD -> setAdd(relations, add.withQuery(query.right()));
            case HOME -> setAdd(relations, add.withQuery(query.home()));
            case END -> setAdd(relations, add.withQuery(query.end()));
            case BACKSPACE -> setAdd(relations, add.withQuery(query.backspace()));
            case DELETE -> setAdd(relations, add.withQuery(query.delete()));
            case OPEN, SAVE -> {
                if (candidates.isEmpty()) {
                    yield Effect.NONE;
                }
                Linked other = candidates.get(add.clampedCursor(candidates.size()));
                if (other.relation() == Linked.Relation.DUPLICATE_OF
                        && detail instanceof IssueScreen issue
                        && issue.head()
                                .filter(head -> head.state() != WorkItem.State.OPEN)
                                .isPresent()) {
                    updateIssue(current -> current.withNote(
                            Optional.of(Note.refused("#" + issue.number() + " is already closed: reopen it first"))));
                    yield Effect.NONE;
                }
                Optional<Linked> replacing = other.relation() == Linked.Relation.PARENT
                        ? rows.stream()
                                .filter(row -> row.relation() == Linked.Relation.PARENT)
                                .findFirst()
                        : Optional.empty();
                yield proposeRelation(
                        relations, new PullChange.Relate(state.open().repo(), true, other, replacing));
            }
            default -> Effect.NONE;
        };
    }

    /** What the add form offers now: the typed reference, then the issues the issues tab read. */
    private List<Linked> relationCandidates(PullPopup.Relations.Add add, DetailScreen detail, List<Linked> rows) {
        OpenRepo open = state.open();
        return add.candidates(open.repo(), detail.number(), open.work().issues().allRows(), rows);
    }

    private Effect setAdd(PullPopup.Relations relations, PullPopup.Relations.Add add) {
        return setPopup(relations.withAdd(Optional.of(add)));
    }

    private Effect proposeRelation(PullPopup.Relations relations, PullChange.Relate change) {
        setPopup(relations.withChange(Optional.of(change)));
        return proposeDetail(PullOperation.RELATE);
    }

    private Effect linksCommand(PullPopup.Links links, Command command) {
        if (links.other().isPresent()) {
            var row = links.other().get();
            if (command == Command.OPEN) {
                setPopup(Optional.empty());
                return openTextLink(row);
            }
            if (command == Command.OPEN_BROWSER) return new Effect.OpenUrl(row.url());
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(links.moved(-1));
            case MOVE_DOWN -> setPopup(links.moved(1));
            case HOME, PAGE_UP -> setPopup(links.moved(-FAR));
            case END, PAGE_DOWN -> setPopup(links.moved(FAR));
            case OPEN -> {
                if (links.session().isPresent()) {
                    setPopup(Optional.empty());
                    yield showSession(links.session().get());
                }
                if (links.branch().isPresent()) {
                    yield openLinkedBranch(links.branch().get());
                }
                yield links.chosen().map(this::follow).orElse(Effect.NONE);
            }
            case OPEN_BROWSER ->
                links.chosen()
                        .map(Linked::url)
                        .or(() -> links.branch().map(LinkedBranch::url))
                        .or(() -> links.session()
                                .flatMap(id -> agents.state().cloud().row(id))
                                .map(row -> row.run().url()))
                        .filter(url -> !url.isBlank())
                        .<Effect>map(Effect.OpenUrl::new)
                        .orElse(Effect.NONE);
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /** The place in a stack of the pull request on screen, once GitHub has given it. */
    private Optional<StackPlace> stackPlace() {
        return state.open().work().pull().flatMap(PullScreen::head).flatMap(PullRequest::stack);
    }

    /** The stack already read for the pull request on screen, when it is still the one GitHub places it in. */
    private Optional<Stack> stackRead() {
        Optional<StackPlace> place = stackPlace();
        return state.open()
                .work()
                .pull()
                .flatMap(pull -> pull.stack().stack())
                // Before the head arrives, the stack read is the one the stacks popup opened the pull request for
                .filter(stack -> place.isEmpty() || place.get().stack() == stack.number());
    }

    /**
     * The key S on a pull request: the stack it is in, read the first time. A pull request in no stack says so. Nothing
     * changes on GitHub.
     */
    private Effect openStack() {
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (pull.proposed().isPresent() || waitsForComment()) {
            return Effect.NONE;
        }
        if (notInStack(pull)) {
            return Effect.NONE;
        }
        int cursor = stackRead().map(stack -> ownRow(stack, pull.number())).orElse(0);
        updatePull(current -> current.withNote(Optional.empty()).withPopup(Optional.of(new PullPopup.Stack(cursor))));
        return stackRead().isPresent() && pull.stack().failure().isEmpty() ? Effect.NONE : readStack(Optional.empty());
    }

    /** Says why the stack cannot be shown yet, or that the pull request is in none: true when it said so. */
    private boolean notInStack(PullScreen pull) {
        if (pull.head().isEmpty()) {
            updatePull(current ->
                    current.withNote(Optional.of(Note.refused("Still asking GitHub for #" + pull.number()))));
            return true;
        }
        if (pull.head().get().stack().isEmpty()) {
            updatePull(current ->
                    current.withNote(Optional.of(Note.info("#" + pull.number() + " is in no stack of pull requests"))));
            return true;
        }
        return false;
    }

    /** The row of the pull request the cursor was on before the stack was read again, else of the one on screen. */
    private static int sameRow(Optional<Stack> before, int cursor, Stack now, int number) {
        return before.map(Stack::topFirst)
                .filter(rows -> cursor < rows.size())
                .map(rows -> ownRow(now, rows.get(cursor).number()))
                .orElseGet(() -> ownRow(now, number));
    }

    /** The row of {@code number} in the stack popup, which lists the top first. */
    private static int ownRow(Stack stack, int number) {
        List<Stack.Pull> rows = stack.topFirst();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).number() == number) {
                return index;
            }
        }
        return 0;
    }

    /** Asks GitHub for the stack of the pull request on screen, the one already read kept until the answer. */
    private Effect readStack(Optional<StackRead.Move> then) {
        Optional<StackPlace> place = stackPlace();
        if (place.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        updatePull(pull -> pull.withStack(pull.stack().requesting(id, then)));
        return new Effect.LoadStack(id, state.open().repo(), place.get().stack());
    }

    /**
     * The keys [ and ] on a pull request: the one just below it in its stack (toward the base), or just above it, opens
     * in its place without the popup, and Esc comes back. The stack is read first when it is not yet.
     */
    private Effect moveInStack(StackRead.Move move) {
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (pull.proposed().isPresent()) {
            return Effect.NONE;
        }
        if (notInStack(pull)) {
            return Effect.NONE;
        }
        StackPlace place = pull.head().get().stack().get();
        boolean below = move == StackRead.Move.BELOW;
        if (below ? place.bottom() : place.top()) {
            String end = below
                    ? "the bottom of stack #" + place.stack() + ": it merges into " + place.base()
                    : "the top of stack #" + place.stack();
            updatePull(current -> current.withNote(Optional.of(Note.info("#" + pull.number() + " is " + end))));
            return Effect.NONE;
        }
        Optional<Stack> stack = stackRead();
        if (stack.isEmpty()) {
            updatePull(
                    current -> current.withNote(Optional.of(Note.info("Asking GitHub for stack #" + place.stack()))));
            return readStack(Optional.of(move));
        }
        Optional<Stack.Pull> next =
                below ? stack.get().below(pull.number()) : stack.get().above(pull.number());
        return next.map(neighbour -> openStacked(neighbour.number(), false)).orElse(Effect.NONE);
    }

    /**
     * Opens #{@code number} of the stack in place of the pull request on screen, which waits behind it, with the stack
     * popup when it was opened from there: Esc comes back to the popup, then to the pull request.
     */
    private Effect openStacked(int number, boolean fromPopup) {
        PullScreen from = state.open().work().pull().orElseThrow();
        if (from.running().isPresent()) {
            updatePull(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        if (number == from.number()) {
            return setPopup(Optional.empty());
        }
        PullScreen kept = from.withNote(Optional.empty()).withProposed(Optional.empty());
        DetailScreen back = fromPopup ? kept : kept.withPopup(Optional.empty());
        return show(PullScreen.opening(number, from.fromDashboard())
                .withBack(Optional.of(back))
                .withStack(from.stack().carried()));
    }

    /** The stack popup: the arrows move, Enter opens the pull request under the cursor here, o on GitHub, r reads again. */
    private Effect stackCommand(PullPopup.Stack popup, Command command) {
        List<Stack.Pull> rows = stackRead().map(Stack::topFirst).orElse(List.of());
        Optional<Stack.Pull> chosen =
                popup.cursor() < rows.size() ? Optional.of(rows.get(popup.cursor())) : Optional.empty();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(popup.moved(-1, rows.size()));
            case MOVE_DOWN -> setPopup(popup.moved(1, rows.size()));
            case HOME, PAGE_UP -> setPopup(popup.moved(-FAR, rows.size()));
            case END, PAGE_DOWN -> setPopup(popup.moved(FAR, rows.size()));
            case OPEN -> chosen.map(pull -> openStacked(pull.number(), true)).orElse(Effect.NONE);
            case REFRESH -> readStack(Optional.empty());
            case OPEN_BROWSER ->
                chosen.<Effect>map(pull -> new Effect.OpenUrl(
                                "https://github.com/" + state.open().repo().fullName() + "/pull/" + pull.number()))
                        .orElse(Effect.NONE);
            case CLOSE_OVERLAY, SORT -> setPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /**
     * GitHub's answer for the stack of the pull request on screen. An answer to an older read, or for a screen left
     * meanwhile, is dropped. A move asked with [ or ] goes on once the stack is in, unless the user began something
     * else.
     */
    public Effect onStack(long requestId, Stack stack) {
        Optional<PullScreen> asked =
                state.open().work().pull().filter(pull -> pull.stack().requestId() == requestId);
        if (asked.isEmpty()) {
            return Effect.NONE;
        }
        Optional<Stack> before = asked.get().stack().stack();
        Optional<StackRead.Move> move = asked.get().stack().move();
        updatePull(pull -> pull.withStack(pull.stack().answered(stack))
                .withPopup(pull.popup()
                        .map(popup -> popup instanceof PullPopup.Stack(int cursor)
                                ? new PullPopup.Stack(sameRow(before, cursor, stack, pull.number()))
                                : popup)));
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (move.isPresent()
                && pullOpen()
                && !state.helpVisible()
                && pull.popup().isEmpty()
                && pull.proposed().isEmpty()
                && state.reader().isEmpty()) {
            updatePull(current -> current.withNote(Optional.empty()));
            return moveInStack(move.get());
        }
        return Effect.NONE;
    }

    /** The stack could not be read: the popup says why, and a move asked with [ or ] says it too. */
    public void onStackFailure(long requestId, String message) {
        Optional<PullScreen> asked =
                state.open().work().pull().filter(pull -> pull.stack().requestId() == requestId);
        if (asked.isEmpty()) {
            return;
        }
        boolean moving = asked.get().stack().move().isPresent();
        updatePull(pull -> pull.withStack(pull.stack().failed(message)));
        if (moving) {
            updatePull(pull -> pull.withNote(Optional.of(Note.refused("Cannot read the stack: " + message))));
        }
    }

    /**
     * Opens a linked or mentioned pull request or issue in place of the one on screen, which waits behind it: Esc comes
     * back to it. One in another repository opens with its repository.
     */
    private Effect follow(Linked item) {
        if (item.kind() == WorkItem.Kind.DISCUSSION) {
            setPopup(Optional.empty());
            var focus = state.open().work().detail().stream()
                    .flatMap(detail -> detail.conversation().stream())
                    .flatMap(comment ->
                            CommentText.links(CommentText.layout(
                                            comment.body(), 120, state.open().textLinks()))
                                    .stream())
                    .flatMap(link -> TextLinks.Destination.parse(link.target()).stream())
                    .filter(target -> target.repo().equals(item.repo()) && target.discussion() == item.number())
                    .flatMap(target -> target.focus().stream())
                    .findFirst();
            return jump(new TextLinks.Destination(item.repo(), item.number(), focus));
        }
        return openItem(item.repo(), item.kind(), item.number());
    }

    /** Opens #{@code number} of {@code repo} in place of the item on screen: here, or with its own repository. */
    private Effect openItem(RepoRef repo, WorkItem.Kind kind, int number) {
        return repo.equals(state.open().repo()) ? openHere(kind, number) : openElsewhere(repo, kind, number);
    }

    /**
     * Opens #{@code number} of another repository, which replaces the open one as the dashboard opens an item. The
     * repository left, with the item on screen, is kept on the new item's screen: Esc brings both back.
     */
    private Effect openElsewhere(RepoRef repo, WorkItem.Kind kind, int number) {
        if (changeRunsInOpenRepo()) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        setReader(Optional.empty());
        updateDetail(current ->
                current.withPopup(Optional.empty()).withNote(Optional.empty()).withProposed(Optional.empty()));
        OpenRepo left = state.open();
        boolean pull = kind == WorkItem.Kind.PULL_REQUEST;
        RepoWork work = RepoWork.initial().withSection(pull ? Section.PULLS : Section.ISSUES);
        work = pull
                ? work.withPull(Optional.of(PullScreen.opening(number, false).withLeft(Optional.of(left))))
                : work.withIssue(Optional.of(IssueScreen.opening(number, false).withLeft(Optional.of(left))));
        setOpen(OpenRepo.of(repo, localClone(repo), cloneRoot).withWork(work));
        // reloadRepo also asks GitHub for the pull request or the issue, since the work now holds it
        return reloadRepo();
    }

    /** Opens #{@code number} of this repository in place of the item on screen, kept behind it for Esc. */
    private Effect openHere(WorkItem.Kind kind, int number) {
        DetailScreen from = state.open().work().detail().orElseThrow();
        Optional<DetailScreen> back = Optional.of(
                from.withPopup(Optional.empty()).withNote(Optional.empty()).withProposed(Optional.empty()));
        return show(
                kind == WorkItem.Kind.PULL_REQUEST
                        ? PullScreen.opening(number, from.fromDashboard()).withBack(back)
                        : IssueScreen.opening(number, from.fromDashboard()).withBack(back));
    }

    /**
     * Puts a pull request or an issue on screen, on its own tab, and reads all of it: one opened by J, or the one it
     * left, which Esc brings back. A screen kept behind another may have missed answers, so it is read again.
     */
    private Effect show(DetailScreen screen) {
        OpenRepo open = state.open();
        RepoWork work = open.work();
        setOpen(open.withWork(
                switch (screen) {
                    case PullScreen pull -> work.withSection(Section.PULLS).withPull(Optional.of(pull));
                    case IssueScreen issue -> work.withSection(Section.ISSUES).withIssue(Optional.of(issue));
                }));
        return screen instanceof PullScreen ? loadPull(PullScreen.Part.all()) : loadIssue(IssueScreen.Part.all());
    }

    private Optional<String> pullUrl() {
        return state.open()
                .work()
                .pull()
                .flatMap(PullScreen::head)
                .map(PullRequest::url)
                .filter(url -> !url.isBlank());
    }

    /**
     * Enter in an editor: the change becomes a proposal for a second Enter to confirm, and the editor waits behind it.
     * Nothing to change closes the editor with the reason.
     */
    private Effect finishEdit(Optional<PullChange> change, PullOperation operation, String unchanged) {
        if (change.isEmpty()) {
            updateDetail(detail -> detail.withPopup(Optional.empty()).withNote(Optional.of(Note.refused(unchanged))));
            return Effect.NONE;
        }
        return proposeDetail(operation);
    }

    /**
     * What the editors start from: the title, the labels and the assignees GitHub has, once the pull request or issue
     * arrived.
     */
    private record Editable(String title, List<String> labels, List<String> assignees, String body) {}

    private Optional<Editable> editable() {
        RepoWork work = state.open().work();
        return work.pull()
                .flatMap(PullScreen::head)
                .map(pull -> new Editable(pull.title(), pull.labels(), pull.assignees(), pull.body()))
                .or(() -> work.issue()
                        .flatMap(IssueScreen::head)
                        .map(issue -> new Editable(issue.title(), issue.labels(), issue.assignees(), issue.body())));
    }

    /** The key e: the title editor, filled with the title GitHub has. */
    private Effect openTitleEditor() {
        return openEditor(item -> {
            updateDetail(current -> current.withPopup(Optional.of(PullPopup.Title.of(item.title()))));
            return Effect.NONE;
        });
    }

    /** The key l: the label picker, with the item's labels ticked while the repository's are read. */
    private Effect openLabels() {
        return openEditor(item -> {
            long id = nextId();
            updateDetail(current -> current.withPopup(Optional.of(PullPopup.Labels.loading(id, item.labels()))));
            return new Effect.LoadLabels(id, state.open().repo());
        });
    }

    /** The key I: the assignee picker, with the item's assignees ticked while the repository's users are read. */
    private Effect openAssignees() {
        return openEditor(item -> {
            long id = nextId();
            updateDetail(current ->
                    current.withPopup(Optional.of(PullPopup.Labels.loading(Picking.ASSIGNEES, id, item.assignees()))));
            return new Effect.LoadAssignees(id, state.open().repo());
        });
    }

    /**
     * Whether Q opens the reviewer picker: on a pull request with nothing over it. Anywhere else, Q quits as q does, so
     * the screens never see it.
     */
    private boolean reviewersKey() {
        return state.screen() == Screen.REPOSITORY
                && pullOpen()
                && !state.helpVisible()
                && !state.quitAsked()
                && state.detailPopup().isEmpty()
                && state.open().work().pull().orElseThrow().proposed().isEmpty();
    }

    /**
     * The key Q: the reviewer picker, with the users and teams asked ticked while those who can be asked are read. Only an
     * open pull request asks for reviews.
     */
    private Effect openReviewers() {
        return openEditor(item -> {
            PullScreen pull = state.open().work().pull().orElseThrow();
            Optional<String> refusal = PullPlan.refusal(pull.detail(), PullOperation.REQUEST_REVIEWS);
            if (refusal.isPresent()) {
                updatePull(current -> current.withNote(Optional.of(Note.refused(refusal.get()))));
                return Effect.NONE;
            }
            PullRequest head = pull.head().orElseThrow();
            long id = nextId();
            updatePull(current -> current.withPopup(
                    Optional.of(PullPopup.Labels.loading(Picking.REVIEWERS, id, head.reviewRequests()))));
            return new Effect.LoadReviewers(id, state.open().repo(), head.author());
        });
    }

    /** An editor opens once the pull request or issue is on screen, and not while a change runs. */
    private Effect openEditor(Function<Editable, Effect> open) {
        Optional<Editable> item = editable();
        if (item.isEmpty()) {
            String what = issueOpen() ? "the issue" : "the pull request";
            updateDetail(current -> current.withNote(Optional.of(Note.refused("Still loading " + what))));
            return Effect.NONE;
        }
        if (detailBusy(state.open())) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        updateDetail(current -> current.withProposed(Optional.empty()).withNote(Optional.empty()));
        return open.apply(item.get());
    }

    /** The key v: the changed files, read from GitHub each time the diff opens. Nothing changes on GitHub. */
    private Effect openDiff() {
        if (waitsForComment()) {
            return Effect.NONE;
        }
        long id = nextId();
        long threads = nextId();
        long viewed = nextId();
        PullScreen pull = state.open().work().pull().orElseThrow();
        Optional<PullRequest> conflicting = pull.head().filter(PullPlan::conflicts);
        PullPopup.Diff diff = conflicting
                .map(head -> PullPopup.Diff.loading(id, head.base()))
                .orElseGet(() -> PullPopup.Diff.loading(id))
                .withThreads(
                        PullPopup.ReviewThreads.reading(threads, state.picker().login())
                                .withPending(pull.pending()))
                .withViewed(PullPopup.Viewed.reading(viewed));
        updatePull(current -> current.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(diff)));
        return new Effect.LoadDiff(id, state.open().repo(), pull.number(), conflicting, threads, viewed);
    }

    /** Tab in the diff: the commits of the pull request, read from GitHub each time they open. */
    private Effect openCommits() {
        long id = nextId();
        long threads = nextId();
        PullScreen pull = state.open().work().pull().orElseThrow();
        updatePull(current -> current.withPopup(Optional.of(PullPopup.Commits.loading(id, nextId())
                .withThreads(
                        PullPopup.ReviewThreads.reading(threads, state.picker().login())))));
        RepoRef repo = state.open().repo();
        // The threads count each commit's review comments
        return new Effect.Batch(List.of(
                new Effect.LoadCommits(id, repo, pull.number()),
                new Effect.LoadReviewThreads(threads, repo, pull.number())));
    }

    /** The repository's labels, for the picker that asked for them. */
    public void onLabels(long requestId, List<String> labels) {
        onLabels(requestId, labels, Map.of());
    }

    /** The repository's labels with GitHub's colour of each, for the picker that asked for them. */
    public void onLabels(long requestId, List<String> labels, Map<String, Integer> colors) {
        updateLabels(requestId, picker -> picker.withAvailable(labels, colors));
        updateBulkLabels(requestId, picker -> picker.withAvailable(labels, colors));
    }

    /** The users the repository lets be assigned, for the assignee picker that asked for them. */
    public void onAssignees(long requestId, List<String> logins) {
        updateLabels(requestId, picker -> picker.withAvailable(logins, Map.of()));
        updateBulkLabels(requestId, picker -> picker.withAvailable(logins, Map.of()));
        updateCompletion(completion -> completion.peopleId() == requestId, c -> c.withPeople(logins));
    }

    /**
     * The users and teams who can be asked to review, for the reviewer picker that asked for them. The author is left
     * out: GitHub does not let them review their own pull request.
     */
    public void onReviewers(long requestId, String author, List<String> names) {
        updateLabels(
                requestId,
                picker -> picker.looking(author, 0, false)
                        .withAvailable(
                                names.stream()
                                        .filter(name -> !name.equalsIgnoreCase(author))
                                        .toList(),
                                Map.of()));
    }

    public void onReviewersFailure(long requestId, String message) {
        updateLabels(requestId, picker -> picker.withFailure("Cannot read who can review: " + message));
    }

    public void onAssigneesFailure(long requestId, String message) {
        updateLabels(requestId, picker -> picker.withFailure("Cannot read the assignable users: " + message));
        updateBulkLabels(requestId, picker -> picker.withFailure("Cannot read the assignable users: " + message));
        updateCompletion(
                completion -> completion.peopleId() == requestId,
                c -> c.withFailure("Cannot read the assignable users: " + message));
    }

    public void onLabelsFailure(long requestId, String message) {
        updateLabels(requestId, picker -> picker.withFailure("Cannot read the labels: " + message));
        updateBulkLabels(requestId, picker -> picker.withFailure("Cannot read the labels: " + message));
    }

    /** The answer goes to the bulk label picker that asked, on the dashboard, the search or a repository tab. */
    private void updateBulkLabels(long requestId, UnaryOperator<BulkLabels> change) {
        Dashboard dashboard = state.dashboard();
        dashboard
                .bulk()
                .labels()
                .filter(picker -> picker.requestId() == requestId)
                .ifPresent(picker -> setDashboard(
                        dashboard.withBulk(dashboard.bulk().withLabels(Optional.of(change.apply(picker))))));
        GlobalSearch search = state.search();
        search.bulk()
                .labels()
                .filter(picker -> picker.requestId() == requestId)
                .ifPresent(picker -> state =
                        state.withSearch(search.withBulk(search.bulk().withLabels(Optional.of(change.apply(picker))))));
        if (state.open() == null) {
            return;
        }
        RepoWork work = state.open().work();
        work.bulk()
                .labels()
                .filter(picker -> picker.requestId() == requestId)
                .ifPresent(picker -> setOpen(state.open()
                        .withWork(work.withBulk(work.bulk().withLabels(Optional.of(change.apply(picker)))))));
    }

    private void updateLabels(long requestId, UnaryOperator<PullPopup.Labels> change) {
        if (state.open() == null) {
            return;
        }
        state.open()
                .work()
                .detail()
                .flatMap(DetailScreen::popup)
                .filter(PullPopup.Labels.class::isInstance)
                .map(PullPopup.Labels.class::cast)
                .filter(picker -> picker.requestId() == requestId)
                .ifPresent(picker -> updateDetail(detail -> detail.withPopup(Optional.of(change.apply(picker)))));
    }

    /** The changed files, for the diff that asked for them: of the pull request, or of one commit. */
    public void onDiff(long requestId, List<FileDiff> files) {
        updateDiff(requestId, diff -> diff.withFiles(files));
    }

    /** One commit's files, and what GitHub says about the commit, for the diff that asked for them. */
    public void onCommitDiff(long requestId, CommitClient.CommitRead read) {
        if (state.jump().orElse(null) instanceof CodeJump.Loading loading && loading.id() == requestId) {
            var detail = read.detail();
            String prefix = loading.target().sha().orElseThrow();
            if (!detail.sha().matches("[a-fA-F0-9]{40}")
                    || !detail.sha().regionMatches(true, 0, prefix, 0, prefix.length())) {
                showJump(new CodeJump.Failed(loading.url(), "GitHub did not return a matching commit"));
                return;
            }
            var commit = new Commit(
                    detail.sha(),
                    detail.headline(),
                    detail.author().name(),
                    detail.author().at());
            showJump(new CodeJump.Diff(
                    loading.url(),
                    loading.target().repo().fullName(),
                    PullPopup.Diff.loading(requestId, commit).withFiles(read.files())));
            return;
        }
        updateDiff(requestId, diff -> {
            PullPopup.Diff filled = diff.withFiles(read.files());
            return diff.about()
                    .map(about -> filled.withAbout(about.withDetail(read.detail())))
                    .orElse(filled);
        });
    }

    /** The checks of a commit and the pull requests that contain it, above its files: the cursor stays on its line. */
    public void onCommitChecks(long requestId, CommitChecks checks) {
        updateDiff(
                diff -> diff.about()
                        .filter(about -> about.checksId() == requestId)
                        .isPresent(),
                diff -> keepingCursor(
                        diff, diff.withAbout(diff.about().orElseThrow().withChecks(checks))));
    }

    public void onDiffFailure(long requestId, String message) {
        if (state.jump().orElse(null) instanceof CodeJump.Loading loading && loading.id() == requestId) {
            showJump(new CodeJump.Failed(loading.url(), message));
            return;
        }
        updateDiff(requestId, diff -> diff.withFailure(message));
    }

    /**
     * The files of the pull request that conflict with its base branch.
     *
     * @param complete false when GitHub listed only part of what the base branch changed
     */
    public void onConflicts(long requestId, MergeConflicts.Report report, boolean complete) {
        updateDiff(
                requestId,
                diff -> diff.conflicts()
                        .map(conflicts -> diff.withConflicts(conflicts.found(report, complete)))
                        .orElse(diff));
    }

    public void onConflictsFailure(long requestId, String message) {
        updateDiff(
                requestId,
                diff -> diff.conflicts()
                        .map(conflicts -> diff.withConflicts(conflicts.failed(message)))
                        .orElse(diff));
    }

    private void updateDiff(long requestId, UnaryOperator<PullPopup.Diff> change) {
        updateDiff(diff -> diff.requestId() == requestId, change);
    }

    /** Changes the diff {@code which} picks, wherever it is shown. */
    private void updateDiff(Predicate<PullPopup.Diff> which, UnaryOperator<PullPopup.Diff> change) {
        agents.updateCommitDiff(which, change);
        updatePullPopup(popup -> switch (popup) {
            case PullPopup.Diff diff when which.test(diff) -> change.apply(diff);
            case PullPopup.Commits commits -> changed(commits, which, change);
            default -> popup;
        });
        updateRepoPopup(popup -> switch (popup) {
            case RepoPopup.File file
            when file.blaming().flatMap(RepoPopup.Blaming::diff).filter(which).isPresent() -> {
                RepoPopup.Blaming blaming = file.blaming().get();
                yield file.withBlaming(
                        Optional.of(blaming.withDiff(blaming.diff().map(change))));
            }
            case RepoPopup.History history -> history.with(changed(history.commits(), which, change));
            case RepoPopup.CloneGraph clone -> clone.with(changed(clone.commits(), which, change));
            case RepoPopup.Compare compare -> compare.with(changed(compare.commits(), which, change));
            default -> popup;
        });
    }

    /** The commits with the diff of the one open changed, when {@code which} picks it. */
    static PullPopup.Commits changed(
            PullPopup.Commits commits, Predicate<PullPopup.Diff> which, UnaryOperator<PullPopup.Diff> change) {
        return commits.diff().filter(which).isPresent()
                ? commits.withDiff(commits.diff().map(change))
                : commits;
    }

    /**
     * Changes the popup of the pull request or issue on screen, or the one a comment or a review is written over: an
     * answer that comes meanwhile is there once the editor closes.
     */
    private void updatePullPopup(UnaryOperator<PullPopup> change) {
        if (state.open() == null) {
            return;
        }
        state.open().work().pull().flatMap(PullScreen::popup).ifPresent(popup -> {
            PullPopup changed = PullPopup.behind(popup, change);
            if (changed != popup) {
                updatePull(pull -> pull.withPopup(Optional.of(changed)));
            }
        });
    }

    /** As {@link #updatePullPopup}, for the popup over the repository's tabs. */
    private void updateRepoPopup(UnaryOperator<RepoPopup> change) {
        if (state.open() == null) {
            return;
        }
        state.open().work().popup().ifPresent(popup -> {
            RepoPopup changed = RepoPopup.behind(popup, change);
            if (changed != popup) {
                setRepoPopup(changed);
            }
        });
    }

    /** The commits of the pull request, for the popup that asked for them. */
    public Effect onCommits(long requestId, List<Commit> commits) {
        return updateCommits(requestId, popup -> popup.withCommits(commits))
                .map(popup -> checkRollups(popup, commits))
                .orElse(Effect.NONE);
    }

    public void onCommitsFailure(long requestId, String message) {
        updateCommits(requestId, popup -> popup.withFailure(message));
    }

    /** The commits popup of the pull request on screen, changed when it is the one that read {@code requestId}. */
    private Optional<PullPopup.Commits> updateCommits(long requestId, UnaryOperator<PullPopup.Commits> change) {
        return pullCommits().filter(popup -> popup.requestId() == requestId).map(popup -> {
            PullPopup.Commits changed = change.apply(popup);
            updatePullPopup(behind -> behind == popup ? changed : behind);
            return changed;
        });
    }

    private Optional<PullPopup.Commits> pullCommits() {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .pull()
                .flatMap(PullScreen::popup)
                .map(PullPopup::behind)
                .filter(PullPopup.Commits.class::isInstance)
                .map(PullPopup.Commits.class::cast);
    }

    /**
     * The read of the checks of {@code page}, just shown in {@code list}, under the list's own id: the commits show at
     * once, and their checks fill in when GitHub answers. Only the commits of the page the list still lacks checks for.
     */
    private Effect checkRollups(PullPopup.Commits list, List<Commit> page) {
        Set<String> unrolled = new HashSet<>(list.unrolled());
        List<String> shas = page.stream()
                .map(Commit::sha)
                .filter(unrolled::contains)
                .distinct()
                .toList();
        if (shas.isEmpty() || state.open() == null) {
            return Effect.NONE;
        }
        return new Effect.LoadCheckRollups(
                list.rollups().requestId(), state.open().repo(), shas);
    }

    /**
     * Where the checks of some commits stand, for the commit list that asked: a pull request's commits, the history or a
     * comparison. An answer for a list no longer on screen is dropped.
     */
    public void onCheckRollups(long requestId, Map<String, CheckRollup> rollups) {
        UnaryOperator<PullPopup.Commits> filled =
                list -> list.rollups().requestId() == requestId ? list.withRollups(rollups) : list;
        updatePullPopup(popup -> popup instanceof PullPopup.Commits commits ? filled.apply(commits) : popup);
        updateRepoPopup(popup -> switch (popup) {
            case RepoPopup.History history -> history.with(filled.apply(history.commits()));
            case RepoPopup.Compare compare -> compare.with(filled.apply(compare.commits()));
            default -> popup;
        });
    }

    private Effect setPopup(PullPopup popup) {
        return setPopup(Optional.of(popup));
    }

    private Effect setPopup(Optional<? extends PullPopup> popup) {
        if (state.discussionPopup().isPresent()) return discussions.popup(popup.map(PullPopup.class::cast));
        updateDetail(detail -> detail.withPopup(popup.map(PullPopup.class::cast)));
        return Effect.NONE;
    }

    /** Applies a change to the pull request or the issue on screen; each wither keeps the screen's own type. */
    private void updateDetail(UnaryOperator<DetailScreen> change) {
        RepoWork work = state.open().work();
        if (work.pull().isPresent()) {
            updatePull(pull -> (PullScreen) change.apply(pull));
        } else if (work.issue().isPresent()) {
            updateIssue(issue -> (IssueScreen) change.apply(issue));
        }
    }

    private Effect setReader(Optional<AppState.Reader> reader) {
        boolean opens = state.reader().isEmpty() && reader.isPresent();
        state = state.withReader(reader);
        if (opens) {
            showFound();
        } else if (reader.isEmpty()
                && state.open() != null
                && state.open().work().textSearch().inReader()) {
            setTextSearch(TextSearch.NONE);
        }
        return Effect.NONE;
    }

    // Text search

    private Effect setTextSearch(TextSearch value) {
        if (state.jump().isPresent()) {
            return showJump(state.jump().get().withSearch(value));
        }
        if (agents.state().popup().orElse(null) instanceof AgentPopup.Work task)
            return agents.setWork(task.with(value));
        if (agents.state().popup().orElse(null) instanceof AgentPopup.Showing showing) {
            agents.setAgentPopup(showing.withSearch(value));
            return Effect.NONE;
        }
        setOpen(state.open().withWork(state.open().work().withTextSearch(value)));
        return Effect.NONE;
    }

    /**
     * The keys of the search in a text: / types it, n and N go over its matches while it is set, and Esc clears it. Empty
     * for any other key, and where the screen shows no text to search: the screen handles them.
     */
    private Optional<Effect> textSearchCommand(Command command) {
        Optional<String> place = TextSearch.place(state());
        if (place.isEmpty()) {
            return Optional.empty();
        }
        Optional<TextSearch> shown = TextSearch.shown(state());
        // A file or a commit opened from a comment covers its popup
        boolean onReader = state.reader().isPresent() && state.jump().isEmpty();
        if (command == Command.START_FILTER) {
            TextSearch search = shown.orElseGet(() -> new TextSearch(place.get(), "", true, onReader, "", -1));
            return Optional.of(setTextSearch(search.withTyping(true)));
        }
        if (shown.isEmpty()) {
            return Optional.empty();
        }
        TextSearch search = shown.get();
        if (search.typing()) {
            return switch (command) {
                case CLOSE_OVERLAY -> Optional.of(setTextSearch(TextSearch.NONE));
                case OPEN -> {
                    stopFinding();
                    yield Optional.of(Effect.NONE);
                }
                case BACKSPACE -> Optional.of(find(search, erasedFrom(search.keyword())));
                case COMPLETE, FOLD, UNFOLD, NONE -> Optional.of(Effect.NONE);
                default -> {
                    stopFinding();
                    yield Optional.empty();
                }
            };
        }
        return switch (command) {
            case FORK -> Optional.of(findNext(search, true));
            case SHOW_INBOX -> Optional.of(findNext(search, false));
            // A search of the conversation outlives the comment popup opened on one of its matches
            case CLOSE_OVERLAY ->
                onReader && !search.inReader() ? Optional.empty() : Optional.of(setTextSearch(TextSearch.NONE));
            default -> Optional.empty();
        };
    }

    /** Ends the typing of a search: the keyword stays, and one left empty goes. */
    private void stopFinding() {
        TextSearch.shown(state())
                .filter(TextSearch::typing)
                .ifPresent(search ->
                        setTextSearch(search.keyword().isBlank() ? TextSearch.NONE : search.withTyping(false)));
    }

    /**
     * The text on screen as its search sees it.
     *
     * @param cursor the entry the cursor is on, 0 in a text of one entry
     * @param row the first row in view of a text that scrolls
     * @param show brings a match in view: it scrolls there, or moves the cursor to its entry
     */
    private record Searched(
            List<TextSearch.Source> sources,
            CommentText.Links links,
            int cursor,
            int row,
            Consumer<TextSearch.Spot> show) {

        List<TextSearch.Spot> spots(String keyword) {
            return TextSearch.spots(sources, links, keyword);
        }
    }

    private Searched searchedDiff(PullPopup.Diff diff, boolean github, Consumer<PullPopup.Diff> move) {
        var rows = TextSearch.patchRows(
                DiffText.layout(diff, AppView.readerTextWidth(width), github).rows());
        return new Searched(
                List.of(new TextSearch.Source(rows)),
                CommentText.Links.NONE,
                0,
                diff.cursor(),
                spot -> move.accept(diff.movedTo(spot.row(), AppView.diffRows(height, diff), rows.size())));
    }

    /** A file in the viewer: its source, where a match also brings its column in view, or its Markdown laid out. */
    private Searched searchedFile(RepoPopup.File file, CommentText.Links links, Consumer<RepoPopup.File> move) {
        int visible = AppView.readerRows(height);
        if (file.laidOut()) {
            return searched(
                    "",
                    file.text().orElseThrow(),
                    links,
                    visible,
                    file.scroll(),
                    (row, last) -> move.accept(file.scrolledTo(row, last)));
        }
        var rows = TextSearch.fileRows(file.text().orElseThrow());
        int cursor = file.blaming().map(RepoPopup.Blaming::cursor).orElse(file.scroll());
        return new Searched(List.of(new TextSearch.Source(rows)), links, 0, cursor, spot -> {
            int row = spot.row();
            int scroll = row < file.scroll() || row >= file.scroll() + visible ? row - visible / 2 : file.scroll();
            int column = CharWidth.of(rows.get(row).text().substring(0, spot.column()));
            int room = AppView.codeRoom(width, file.lineCount(), file.blaming().isPresent());
            int left = column < file.column() || column >= file.column() + room
                    ? Math.max(0, column - room / 3)
                    : file.column();
            move.accept(file.withBlaming(file.blaming().map(blame -> blame.withCursor(row)))
                    .scrolledTo(scroll, file.lineCount() - visible)
                    .shifted(left - file.column()));
        });
    }

    /** The conversation with an agent: a match stops the view from following the answer, which may still arrive. */
    private Searched searchedConversation(AgentPopup.Showing showing) {
        AgentQuestion run = agents.state().run(showing.runId()).orElseThrow();
        List<CommentText.Row> rows = AgentAnswerText.rows(run, AgentView.agentTextWidth(width));
        int visible = AgentView.agentVisibleRows(run, width, height);
        int last = Math.max(0, rows.size() - visible);
        int start = showing.following() ? last : Math.min(showing.scroll(), last);
        return new Searched(List.of(new TextSearch.Source(rows)), CommentText.Links.NONE, 0, start, spot -> {
            boolean inSight = spot.row() >= start && spot.row() < start + visible;
            agents.setAgentPopup(showing.scrolled(inSight ? start : Clamp.to(spot.row() - visible / 2, last), false));
        });
    }

    /** Called only where {@link TextSearch#place} names a text. */
    private Searched searched() {
        switch (state.jump().orElse(null)) {
            case CodeJump.Diff jump -> {
                return searchedDiff(jump.diff(), true, moved -> showJump(jump.moved(moved)));
            }
            case CodeJump.File jump -> {
                return searchedFile(jump.file(), jump.links(), moved -> showJump(jump.moved(moved)));
            }
            case null, default -> {}
        }
        if (agents.state().popup().orElse(null) instanceof AgentPopup.Work task) {
            return searchedDiff(
                    task.shownDiff().orElseThrow(),
                    false,
                    moved -> agents.setWork(
                            task.onCommits()
                                    ? task.with(task.commits().withDiff(Optional.of(moved)))
                                    : task.with(moved)));
        }
        if (agents.state().popup().orElse(null) instanceof AgentPopup.Showing showing) {
            return searchedConversation(showing);
        }
        OpenRepo open = state.open();
        CommentText.Links links = open.textLinks();
        if (state.reader().isPresent()) {
            AppState.Reader reader = state.reader().get();
            Comment comment = reader.comment();
            return searched(
                    TextSearch.key(comment),
                    comment.body(),
                    links,
                    AppView.readerRows(height),
                    reader.scroll(),
                    (row, last) -> setReader(Optional.of(reader.scrolled(row - reader.scroll(), last))));
        }
        RepoPopup popup = state.repoPopup().orElse(null);
        Optional<PullPopup.Diff> patch = TextSearch.diff(state);
        if (patch.isPresent()) {
            PullPopup.Diff diff = patch.get();
            boolean github = switch (popup) {
                case RepoPopup.Changes _, RepoPopup.Stashes _, RepoPopup.CloneGraph _ -> false;
                case RepoPopup.File file -> file.commit().isPresent();
                case null, default -> true;
            };
            return searchedDiff(diff, github, moved -> {
                switch (popup) {
                    case RepoPopup.Changes _ -> setRepoPopup(new RepoPopup.Changes(moved));
                    case RepoPopup.Stashes stashes -> setRepoPopup(stashes.withDiff(Optional.of(moved)));
                    case null, default -> updateDiff(current -> current == diff, _ -> moved);
                }
            });
        }
        int visible = AppView.readerRows(height);
        Optional<LogView> job = TextSearch.log(state);
        if (job.isPresent()) {
            LogView log = job.get();
            var rows = TextSearch.logRows(
                    log.layout(AppView.readerTextWidth(width)).rows());
            return new Searched(List.of(new TextSearch.Source(rows)), links, 0, log.scroll(), spot -> {
                if (spot.row() < log.scroll() || spot.row() >= log.scroll() + visible)
                    updateLog(
                            log.requestId(),
                            current -> current.scrolledTo(spot.row() - visible / 2, rows.size() - visible));
            });
        }
        if (popup instanceof RepoPopup.File file) {
            return searchedFile(file, open.links(file.path(), file.commit()), this::setRepoPopup);
        }
        int inner = width - AppView.TILE_COLUMNS;
        if (open.work().detailOpen()) {
            DetailScreen detail = open.work().detail().orElseThrow();
            return new Searched(TextSearch.sources(detail, inner), links, detail.clampedCursor(), 0, spot -> {
                if (spot.entry() != detail.clampedCursor()) {
                    updateDetail(current -> current.withCursor(spot.entry()));
                }
            });
        }
        if (open.work().discussion().isPresent()) {
            DiscussionScreen screen = open.work().discussion().get();
            return new Searched(TextSearch.sources(screen, inner), links, screen.clampedCursor(), 0, spot -> {
                int delta = spot.entry() - screen.clampedCursor();
                if (delta != 0) {
                    setOpen(state.open()
                            .withWork(state.open().work().withDiscussion(Optional.of(screen.moved(delta)))));
                }
            });
        }
        return switch (state.repoPopup().orElseThrow()) {
            case RepoPopup.ReleasePage page ->
                searched(
                        "",
                        page.release().notes(),
                        links,
                        AppView.releaseNotesRows(height, page.release()),
                        page.scroll(),
                        // The arrows go on from the match, so they leave the files
                        (row, last) -> setRepoPopup((page.onFiles() ? page.switched() : page).scrolledTo(row, last)));
            case SecurityPopup security -> {
                SecurityPopup.AlertPage page = security.page().orElseThrow();
                yield searched(
                        "",
                        SecurityModel.alertDescription(page.alert(), AppView.readerTextWidth(width)),
                        links,
                        SecurityView.alertTextRows(height, page.alert()),
                        page.scroll(),
                        (row, last) -> setRepoPopup(security.withPage(Optional.of(page.scrolledTo(row, last)))));
            }
            default -> throw new IllegalStateException("No text to search");
        };
    }

    /** A text that scrolls: a match out of its {@code visible} rows comes to the middle of them. */
    private Searched searched(
            String key,
            String body,
            CommentText.Links links,
            int visible,
            int scroll,
            BiConsumer<Integer, Integer> scrollTo) {
        int textWidth = AppView.readerTextWidth(width);
        return new Searched(List.of(new TextSearch.Source(key, body, textWidth)), links, 0, scroll, spot -> {
            if (spot.row() < scroll || spot.row() >= scroll + visible) {
                int last = CommentText.layout(body, textWidth, links).size() - visible;
                scrollTo.accept(spot.row() - visible / 2, last);
            }
        });
    }

    /** The keyword changes: the search stays on the match it was on while it still holds, or goes to the next one. */
    private Effect find(TextSearch search, String keyword) {
        Searched text = searched();
        List<TextSearch.Spot> before = text.spots(search.keyword());
        int current = search.current(before, text.sources(), text.cursor());
        List<TextSearch.Spot> spots = text.spots(keyword);
        TextSearch next = search.withKeyword(keyword);
        if (spots.isEmpty()) {
            return setTextSearch(next.at("", -1));
        }
        int found = current < 0
                ? TextSearch.from(spots, text.cursor(), text.row(), 0)
                : TextSearch.from(
                        spots,
                        before.get(current).entry(),
                        before.get(current).row(),
                        before.get(current).column());
        return showMatch(next, text, spots.get(found));
    }

    /** n and N: the match after or before the current one, or the cursor when none is. The ends of the text meet. */
    private Effect findNext(TextSearch search, boolean forward) {
        Searched text = searched();
        List<TextSearch.Spot> spots = text.spots(search.keyword());
        if (spots.isEmpty()) {
            return Effect.NONE;
        }
        int current = search.current(spots, text.sources(), text.cursor());
        int next = current >= 0
                ? current + (forward ? 1 : -1)
                : TextSearch.from(spots, text.cursor(), text.row(), 0) - (forward ? 0 : 1);
        return showMatch(search, text, spots.get(Math.floorMod(next, spots.size())));
    }

    /** The comment popup opened from a searched conversation starts on the match it was on, or on its first one. */
    private void showFound() {
        Optional<TextSearch> search = TextSearch.shown(state());
        if (search.isEmpty()) {
            return;
        }
        Searched text = searched();
        List<TextSearch.Spot> spots = text.spots(search.get().keyword());
        if (!spots.isEmpty()) {
            int current = search.get().current(spots, text.sources(), text.cursor());
            showMatch(search.get(), text, spots.get(Math.max(0, current)));
        }
    }

    private Effect showMatch(TextSearch search, Searched text, TextSearch.Spot spot) {
        text.show().accept(spot);
        return setTextSearch(search.at(text.sources().get(spot.entry()).key(), spot.match()));
    }

    /** The upstream popup takes the keys while it is open: it moves, pages, opens or closes, nothing else. */
    private Effect upstreamCommand(Command command) {
        AppState.Upstream upstream = state.upstream().orElseThrow();
        int page = AppView.upstreamRows(height);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setUpstream(Optional.of(upstream.moved(-1)));
            case MOVE_DOWN -> setUpstream(Optional.of(upstream.moved(1)));
            case PAGE_UP -> setUpstream(Optional.of(upstream.moved(-page)));
            case PAGE_DOWN -> setUpstream(Optional.of(upstream.moved(page)));
            case HOME -> setUpstream(Optional.of(upstream.moved(-FAR)));
            case END -> setUpstream(Optional.of(upstream.moved(FAR)));
            case CLOSE_OVERLAY -> setUpstream(Optional.empty());
            case OPEN ->
                upstream.options().isEmpty()
                        ? setUpstream(Optional.empty())
                        : openUpstream(upstream.options().get(upstream.cursor()));
            default -> Effect.NONE;
        };
    }

    /**
     * The key f: opens the upstream of a fork, from the repository list or the overview. When the parent and the source
     * differ, a popup lets the user pick one. Nothing changes on GitHub.
     */
    private Effect upstream() {
        if (state.helpVisible()) {
            return Effect.NONE;
        }
        switch (state.screen()) {
            case PICKER -> {
                PickerState picker = state.picker();
                Optional<Entry> selected = picker.selected();
                if (picker.context().open() || selected.isEmpty()) {
                    return Effect.NONE;
                }
                long id = nextId();
                setUpstream(
                        Optional.of(AppState.Upstream.loading(id, selected.get().repo())));
                return new Effect.FindUpstream(id, selected.get().repo());
            }
            case REPOSITORY -> {
                OpenRepo open = state.open();
                if (open.work().detailOpen()
                        || open.work().section() != Section.OVERVIEW
                        || open.proposed().isPresent()) {
                    return Effect.NONE;
                }
                if (open.info().isEmpty()) {
                    setOpen(open.withNote(Optional.of(Note.refused("Still asking GitHub whether this is a fork"))));
                    return Effect.NONE;
                }
                return switch (open.info().get()) {
                    case RepoInfo.Details details when details.fork() -> chooseUpstream(0, details);
                    case RepoInfo.Details _ -> {
                        setOpen(open.withNote(Optional.of(Note.refused("This is not a fork: it has no upstream"))));
                        yield Effect.NONE;
                    }
                    case RepoInfo.Unavailable unavailable -> {
                        setOpen(open.withNote(Optional.of(
                                Note.refused("Cannot tell whether this is a fork: " + unavailable.reason()))));
                        yield Effect.NONE;
                    }
                    case RepoInfo.Gone gone -> {
                        setOpen(open.withNote(Optional.of(Note.refused(RepoPlan.goneWords(gone)))));
                        yield Effect.NONE;
                    }
                };
            }
            case SEARCH, DASHBOARD, INBOX, FEED -> {
                return Effect.NONE;
            }
        }
        return Effect.NONE;
    }

    /**
     * The key F: lists the forks of the repository selected in the list or open on the overview in a popup, the user's
     * own and their organisations' first. Enter opens one. Nothing changes on GitHub.
     */
    private Effect forks() {
        if (state.helpVisible()) {
            return Effect.NONE;
        }
        Optional<RepoRef> repo = switch (state.screen()) {
            case PROFILE -> throw new IllegalStateException();
            case AGENTS ->
                agents.state().selectedRow().flatMap(row -> switch (row) {
                    case AgentQuestion run -> Optional.of(run.repo());
                    case ResumedRow resumed -> Optional.of(resumed.agent().repo());
                    case CloudRow cloud -> cloud.run().repo();
                });
            case PICKER ->
                state.picker().context().open()
                        ? Optional.empty()
                        : state.picker().selected().map(Entry::repo);
            case REPOSITORY -> {
                OpenRepo open = state.open();
                yield open.work().detailOpen()
                                || open.work().section() != Section.OVERVIEW
                                || open.proposed().isPresent()
                        ? Optional.empty()
                        : Optional.of(open.repo());
            }
            case SEARCH, DASHBOARD, INBOX, FEED -> Optional.empty();
        };
        if (repo.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setUpstream(Optional.of(AppState.Upstream.loading(id, repo.get(), AppState.Upstream.Kind.FORK)));
        return new Effect.FindForks(id, repo.get(), state.picker().login());
    }

    /**
     * GitHub's forks of the repository the popup asked about, all in the popup: the user's own first, then their
     * organisations', then the others in GitHub's order.
     */
    public Effect onForks(long requestId, RepoForks found) {
        Optional<AppState.Upstream> popup = state.upstream();
        if (popup.isEmpty() || popup.get().requestId() != requestId) {
            return Effect.NONE;
        }
        RepoRef repo = popup.get().fork();
        if (found.failure().isPresent()) {
            return setUpstream(Optional.of(new AppState.Upstream(
                    requestId, repo, List.of(), 0, found.failure(), AppState.Upstream.Kind.FORK)));
        }
        Optional<String> login = state.picker().login();
        List<String> organisations = state.picker().organisations();
        List<RepoRef> options = found.forks().stream()
                .sorted(Comparator.comparingInt(
                        fork -> ForkOwner.of(fork, login, organisations).ordinal()))
                .toList();
        Optional<String> note = options.isEmpty() ? Optional.of(repo.fullName() + " has no fork") : Optional.empty();
        return setUpstream(
                Optional.of(new AppState.Upstream(requestId, repo, options, 0, note, AppState.Upstream.Kind.FORK)));
    }

    /** GitHub's answer for the repository whose upstream the popup asked for. */
    public Effect onUpstream(long requestId, RepoInfo info) {
        Optional<AppState.Upstream> upstream = state.upstream();
        if (upstream.isEmpty() || upstream.get().requestId() != requestId) {
            return Effect.NONE;
        }
        return switch (info) {
            case RepoInfo.Details details -> chooseUpstream(requestId, details);
            case RepoInfo.Unavailable unavailable ->
                setUpstream(Optional.of(new AppState.Upstream(
                        requestId, upstream.get().fork(), List.of(), 0, Optional.of(unavailable.reason()))));
            case RepoInfo.Gone gone ->
                setUpstream(Optional.of(new AppState.Upstream(
                        requestId, upstream.get().fork(), List.of(), 0, Optional.of(RepoPlan.goneWords(gone)))));
        };
    }

    /** One upstream opens at once; two go to the popup; none leaves a note in the popup. */
    private Effect chooseUpstream(long requestId, RepoInfo.Details details) {
        List<RepoRef> options = details.upstreams();
        if (options.size() == 1) {
            return openUpstream(options.getFirst());
        }
        Optional<String> note = options.isEmpty()
                ? Optional.of(details.repo().fullName() + " is not a fork: it has no upstream")
                : Optional.empty();
        return setUpstream(Optional.of(new AppState.Upstream(requestId, details.repo(), options, 0, note)));
    }

    /** Opens the repository screen of an upstream or a fork, with its local clone when one was found. Esc goes home. */
    private Effect openUpstream(RepoRef repo) {
        if (changeRunsInOpenRepo()) {
            Optional<AppState.Upstream> popup = state.upstream();
            if (popup.isPresent()) {
                AppState.Upstream asked = popup.get();
                return setUpstream(Optional.of(new AppState.Upstream(
                        asked.requestId(), asked.fork(), List.of(), 0, Optional.of(WAIT), asked.kind())));
            }
            setOpen(state.open().withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        PickerState picker = state.picker();
        state = new AppState(
                Screen.REPOSITORY,
                state.home(),
                OpenRepo.of(repo, localClone(repo), cloneRoot),
                picker.withFilter(picker.filter(), false, picker.clampedCursor()),
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        return reloadRepo();
    }

    private Effect setUpstream(Optional<AppState.Upstream> upstream) {
        state = state.withUpstream(upstream);
        return Effect.NONE;
    }

    /** The key /: the picker, the focused dashboard tile or the open repository tab starts taking a keyword. */
    private Effect startFilter() {
        switch (state.screen()) {
            case PICKER -> {
                PickerState picker = state.picker();
                if (!picker.context().open()) {
                    setPicker(picker.withFilter(picker.filter(), true, picker.clampedCursor()));
                }
            }
            case DASHBOARD -> {
                if (state.dashboard().bulk().proposed().isEmpty()) {
                    focusedFilter().ifPresent(filter -> setFocusedFilter(filter.withTyping(true)));
                }
            }
            case INBOX -> {
                if (state.inbox().triage().proposed().isEmpty()) {
                    focusedFilter().ifPresent(filter -> setFocusedFilter(filter.withTyping(true)));
                }
            }
            case SEARCH, FEED -> focusedFilter().ifPresent(filter -> setFocusedFilter(filter.withTyping(true)));
            case PROFILE -> throw new IllegalStateException();
            case AGENTS -> {
                if (agents.list().proposed().isEmpty()) {
                    focusedFilter().ifPresent(filter -> setFocusedFilter(filter.withTyping(true)));
                }
            }
            case REPOSITORY -> {
                // Enter ends the typing and would also confirm what waits behind it
                if (!proposalWaits()) {
                    focusedFilter().ifPresent(filter -> setFocusedFilter(filter.withTyping(true)));
                }
            }
        }
        return Effect.NONE;
    }

    /** Whether the open repository asks for a confirmation, of a change on the overview or of a bulk change. */
    private boolean proposalWaits() {
        OpenRepo open = state.open();
        return open.proposed().isPresent() || open.work().bulk().proposed().isPresent();
    }

    /** The key S: a popup offers the orders of the list in view, with the cursor on the current one. */
    private Effect sort() {
        if (state.helpVisible()) {
            return Effect.NONE;
        }
        if (state.screen() == Screen.PICKER) {
            PickerState picker = state.picker();
            if (!picker.context().open()) {
                List<String> options =
                        Arrays.stream(RepoSort.values()).map(RepoSort::label).toList();
                int current = picker.sort().ordinal();
                state = state.withSortMenu(Optional.of(new AppState.SortMenu(options, current, current)));
            }
            return Effect.NONE;
        }
        if (onActions()) {
            List<String> options =
                    Arrays.stream(RunSort.values()).map(RunSort::label).toList();
            int current = state.open().work().actions().sort().ordinal();
            state = state.withSortMenu(Optional.of(new AppState.SortMenu(options, current, current)));
            return Effect.NONE;
        }
        if (state.onAgents()) {
            if (agents.list().proposed().isEmpty()) {
                List<String> options =
                        Arrays.stream(AgentSort.values()).map(AgentSort::label).toList();
                int current = agents.list().sort().ordinal();
                state = state.withSortMenu(Optional.of(new AppState.SortMenu(options, current, current)));
            }
            return Effect.NONE;
        }
        if (state.screen() == Screen.INBOX) {
            List<String> options =
                    Arrays.stream(InboxSort.values()).map(InboxSort::label).toList();
            int current = state.inbox().sort().ordinal();
            state = state.withSortMenu(Optional.of(new AppState.SortMenu(options, current, current)));
            return Effect.NONE;
        }
        if (onReleases()) {
            List<String> options =
                    Arrays.stream(ReleaseSort.values()).map(ReleaseSort::label).toList();
            int current = state.open().work().releases().sort().ordinal();
            state = state.withSortMenu(Optional.of(new AppState.SortMenu(options, current, current)));
            return Effect.NONE;
        }
        focusedFilter().ifPresent(filter -> {
            List<ListSort> choices = sortChoices();
            List<String> options = choices.stream().map(ListSort::label).toList();
            int current = Math.max(0, choices.indexOf(filter.sort()));
            state = state.withSortMenu(Optional.of(new AppState.SortMenu(options, current, current)));
        });
        return Effect.NONE;
    }

    /**
     * The orders of the focused pull request or issue list. The dashboard mixes repositories and its tiles hold pull
     * requests; a repository tab holds one repository, and its issues tab no pull request.
     */
    private List<ListSort> sortChoices() {
        boolean dashboard = state.screen() == Screen.DASHBOARD;
        boolean pulls = dashboard
                || (state.screen() == Screen.REPOSITORY && state.open().work().section() == Section.PULLS);
        return ListSort.choices(dashboard, pulls);
    }

    /** The sort popup takes the keys while it is open: it moves, applies or closes, nothing else. */
    private Effect sortMenuCommand(Command command) {
        AppState.SortMenu menu = state.sortMenu().orElseThrow();
        switch (command) {
            case QUIT -> {
                return Effect.QUIT;
            }
            case MOVE_UP -> state = state.withSortMenu(Optional.of(menu.moved(-1)));
            case MOVE_DOWN -> state = state.withSortMenu(Optional.of(menu.moved(1)));
            case CLOSE_OVERLAY, SORT -> state = state.withSortMenu(Optional.empty());
            case OPEN -> {
                state = state.withSortMenu(Optional.empty());
                applySort(menu.cursor());
            }
            default -> {}
        }
        return Effect.NONE;
    }

    /** The order at {@code index} of the popup: the cursor stays on the item it was on. */
    private void applySort(int index) {
        if (state.repoPopup().orElse(null) instanceof SecurityPopup security) {
            setRepoPopup(security.withSort(AlertSort.choices(security.kind()).get(index)));
            return;
        }
        if (state.screen() == Screen.PICKER) {
            setPicker(state.picker().withSort(RepoSort.values()[index]));
            return;
        }
        if (onActions()) {
            setActions(state.open().work().actions().withSort(RunSort.values()[index]));
            return;
        }
        if (state.onAgents()) {
            agents.setAgentList(agents.list().withSort(AgentSort.values()[index]));
            return;
        }
        if (state.screen() == Screen.INBOX) {
            setInbox(state.inbox().withSort(InboxSort.values()[index]));
            return;
        }
        if (onReleases()) {
            setReleases(state.open().work().releases().withSort(ReleaseSort.values()[index]));
            return;
        }
        if (discussions.onTab()) {
            discussions.sort(index);
            return;
        }
        ListSort chosen = sortChoices().get(index);
        focusedFilter().ifPresent(filter -> setFocusedFilter(filter.withSort(chosen)));
    }

    /** Tab while a filter is typed: the word being typed is completed to a qualifier the list knows. */
    private Effect complete() {
        PickerState picker = state.picker();
        if (state.screen() == Screen.PICKER) {
            if (picker.filtering() && !picker.context().open()) {
                String completed = completedIn(picker.filter(), PickerState.QUALIFIERS);
                if (!completed.equals(picker.filter())) {
                    setPicker(picker.withFilter(completed, true, 0));
                }
            }
            return Effect.NONE;
        }
        focusedFilter()
                .filter(ListFilter::typing)
                .ifPresent(filter ->
                        setFocusedFilter(filter.withKeyword(completedIn(filter.keyword(), qualifiers()), true)));
        return Effect.NONE;
    }

    private Effect type(int codePoint) {
        if (state.helpVisible()) {
            return typeHelp(codePoint);
        }
        PickerState picker = state.picker();
        String text = new String(Character.toChars(codePoint));
        Optional<TextSearch> finding = TextSearch.shown(state()).filter(TextSearch::typing);
        if (finding.isPresent()) {
            return find(finding.get(), typedInto(finding.get().keyword(), text));
        }
        if (state.typingRepoName()) {
            // A GitHub name has no spaces: the name is typed as letters, digits and - . _ /
            boolean nameCharacter = isLoginCharacter(codePoint) || codePoint == '/';
            switch (state.repoAction().orElseThrow()) {
                case RepoAction.Delete delete
                when nameCharacter ->
                    state = state.withRepoAction(Optional.of(delete.withTyped(typedInto(delete.typed(), text))));
                // A phrase such as "delete 3 forks" has spaces
                case RepoAction.Bulk bulk
                when nameCharacter || codePoint == ' ' ->
                    state = state.withRepoAction(Optional.of(bulk.withTyped(typedInto(bulk.typed(), text))));
                default -> {}
            }
            return Effect.NONE;
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.GitHubBranches branches) {
            return setRepoPopup(branches.withFilter(typedInto(branches.filter(), text)));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Workflows workflows && workflows.typing()) {
            return setRepoPopup(workflows.withFilter(typedInto(workflows.filter(), text), true));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Tags tags && tags.typing()) {
            // A tag name has no space: in a clone, space marks the tag under the cursor for a deletion
            return text.equals(" ") && tags.local()
                    ? setRepoPopup(tags.toggledMark())
                    : setRepoPopup(tags.withFilter(typedInto(tags.filter(), text)));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Topics topics && topics.typing()) {
            return setRepoPopup(topics.withFilter(typedInto(topics.filter(), text)));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.GitDetails details && details.typing()) {
            RepoPopup.Config config = details.config().orElseThrow();
            return setRepoPopup(details.with(config.withFilter(typedInto(config.filter(), text))));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.CloneGraph clone
                && clone.picking().isPresent()) {
            return setRepoPopup(
                    clone.pickerFiltered(typedInto(clone.picking().get().filter(), text)));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.CommitLog log && log.typing()) {
            return setRepoPopup(log.searching(search -> search.withKeyword(typedInto(search.keyword(), text))));
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.FindFile find) {
            return setRepoPopup(find.withFilter(typedInto(find.filter(), text)));
        }
        Optional<RepoPopup.LineInput> input = AppState.lineInput(state.repoPopup());
        if (input.isPresent()) {
            return setLineInput(input.get().withValue(typedInto(input.get().current(), text)));
        }
        Optional<Effect> typed = security.type(text);
        if (typed.isPresent()) {
            return typed.get();
        }
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Search search) {
            return setRepoPopup(search.withQuery(typedInto(search.query(), text)));
        }
        if (state.detailPopup().orElse(null) instanceof PullPopup.Labels labels && labels.typing()) {
            return filterNames(labels, typedInto(labels.filter(), text));
        }
        if (state.detailPopup().orElse(null) instanceof PullPopup.Transfer transfer) {
            return text.isBlank() ? Effect.NONE : setPopup(transfer.withFilter(typedInto(transfer.filter(), text)));
        }
        // A branch name has no space
        if (state.detailPopup().orElse(null) instanceof PullPopup.Base base) {
            return text.isBlank() ? Effect.NONE : setPopup(base.withFilter(typedInto(base.filter(), text)));
        }
        if (state.detailPopup().orElse(null) instanceof PullPopup.LinkBranch branch
                && branch.picking().isPresent()) {
            PullPopup.Base base = branch.picking().get();
            return text.isBlank()
                    ? Effect.NONE
                    : setPopup(branch.withPicking(Optional.of(base.withFilter(typedInto(base.filter(), text)))));
        }
        if (state.pickingBranch()) {
            RepoPopup.Branches branches = (RepoPopup.Branches) state.repoPopup().orElseThrow();
            // The ways to delete a branch take no text: the filter stays as it was
            if (branches.deletion().isPresent()) {
                return Effect.NONE;
            }
            // A branch name has no space: space marks the branch under the cursor for a deletion, except right after a
            // qualifier, where it starts the next word of the filter
            return text.equals(" ") && !branches.afterQualifier()
                    ? markBranch(branches)
                    : setRepoPopup(branches.withFilter(typedInto(branches.filter(), text)));
        }
        if (state.editingText()) {
            return paste(text);
        }
        if (state.choosingContext()) {
            if (isLoginCharacter(codePoint)) {
                Dashboard dashboard = state.dashboard();
                DashboardContext.Chooser chooser = dashboard.context().chooser().orElseThrow();
                setDashboard(dashboard.withChooser(Optional.of(chooser.typed(typedInto(chooser.login(), text)))));
            }
        } else if (state.screen() == Screen.PICKER && picker.context().open()) {
            if (isLoginCharacter(codePoint)) {
                Context context = picker.context();
                setPicker(picker.withContext(
                        new Context(true, context.cursor(), typedInto(context.slug(), text), "", false)));
            }
        } else if (state.screen() == Screen.PICKER && picker.filtering()) {
            setPicker(picker.withFilter(typedInto(picker.filter(), text), true, 0));
        } else if (filtering()) {
            ListFilter filter = focusedFilter().orElseThrow();
            setFocusedFilter(filter.withKeyword(typedInto(filter.keyword(), text), true));
        }
        return Effect.NONE;
    }

    /** Whether the scope dialog of the repository list, or the dashboard's context popup, takes an owner's name. */
    private boolean typingScope() {
        return state.choosingContext()
                || state.screen() == Screen.PICKER && state.picker().context().open();
    }

    /**
     * The filter of the list the keys act on: the focused dashboard tile, or the pull requests or issues tab of a
     * repository. Empty on the picker, on the overview, and while a pull request is open.
     */
    private Optional<ListFilter> focusedFilter() {
        if (state.onAgents()) {
            return Optional.of(agents.list().filter());
        }
        return switch (state.screen()) {
            case PICKER -> Optional.empty();
            case PROFILE, AGENTS -> throw new IllegalStateException();
            case DASHBOARD ->
                Optional.of(state.dashboard().filter(state.dashboard().focus()));
            case INBOX -> Optional.of(state.inbox().filter());
            case SEARCH -> Optional.of(state.search().typed());
            case FEED -> Optional.of(state.feed().filter());
            case REPOSITORY ->
                state.open().work().detailOpen()
                        ? Optional.empty()
                        : state.open().work().filter();
        };
    }

    private void setFocusedFilter(ListFilter filter) {
        if (state.onAgents()) {
            agents.setAgentList(agents.list().withFilter(filter));
            return;
        }
        switch (state.screen()) {
            case PICKER -> {}
            case PROFILE, AGENTS -> throw new IllegalStateException();
            case DASHBOARD ->
                setDashboard(state.dashboard().withFilter(state.dashboard().focus(), filter));
            case INBOX -> setInbox(state.inbox().withFilter(filter));
            case SEARCH -> state = state.withSearch(state.search().editing(filter));
            case FEED -> setFeed(state.feed().withFilter(filter));
            case REPOSITORY -> setOpen(state.open().withWork(state.open().work().withFilter(filter)));
        }
    }

    /** Enter and a cursor move end typing: the keyword stays, and the keys are commands again. */
    private void stopTyping() {
        if (state.screen() == Screen.PICKER) {
            PickerState picker = state.picker();
            if (picker.filtering() && !picker.context().open()) {
                setPicker(picker.withFilter(picker.filter(), false, picker.clampedCursor()));
            }
            return;
        }
        if (state.screen() == Screen.DASHBOARD) {
            setDashboard(state.dashboard().stoppedTyping());
            return;
        }
        focusedFilter().filter(ListFilter::typing).ifPresent(filter -> setFocusedFilter(filter.withTyping(false)));
    }

    private Instant now() {
        return Instant.now(clock);
    }

    /** Whether the list on screen takes typed text, the agents screen's included: the model keeps its runs apart. */
    private boolean filtering() {
        return state.withAgents(agents.state()).filtering();
    }

    /** Applies a scan result, unless a newer load replaced it. */
    public void onLocals(long requestId, List<LocalClone> locals) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId()) {
            answerList(current -> current.withLocals(locals));
            agents.onClones();
        }
    }

    /** Applies the owner list, unless a newer load replaced it. Failures are shown by the remote list instead. */
    public void onOwners(long requestId, RepoListing listing) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId() && listing instanceof RepoListing.Owners owners) {
            agents.cloudAccount(Optional.of(owners.login()));
            // The organisations join the scope dialog above "Everything": its cursor stays on the option it was on
            RepoScope chosen = picker.chosenOption();
            PickerState found = picker.withOwners(owners);
            setPicker(found.withContext(
                    found.context().withCursor(Math.max(0, found.options().indexOf(chosen)))));
            offerTracking();
        }
    }

    /** The local clones of the list whose repository GitHub cannot find, unless a newer load replaced the list. */
    public void onGone(long requestId, Set<RepoRef> gone) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId()) {
            answerList(current -> current.withGone(gone));
        }
    }

    public void onRemote(long requestId, RepoListing listing) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId()) {
            if (listing instanceof RepoListing.NoToken || listing instanceof RepoListing.Rejected) {
                agents.cloudAccount(Optional.empty());
            } else if (listing instanceof RepoListing.Found found) {
                agents.cloudAccount(Optional.of(found.login()));
            }
            answerList(current -> current.withRemote(listing));
            offerTracking();
        }
    }

    /** Applies one dashboard group, unless a newer load replaced the dashboard. */
    public void onDashboard(long requestId, Dashboard.Group group, Items items) {
        if (requestId == state.dashboard().requestId()) {
            setDashboard(state.dashboard().withItems(group, items, now()));
        }
    }

    /**
     * The review decisions and the checks of the dashboard's pull requests, read after their rows. Only those are taken:
     * a row changed or removed here since the search keeps its change.
     */
    public void onDashboardDecisions(long requestId, List<WorkItem> pulls) {
        if (requestId == state.dashboard().requestId()) {
            setDashboard(state.dashboard().withDecisions(pulls));
        }
    }

    /** The searches of a dashboard group have given their last answer. */
    public void onDashboardDone(long requestId, Dashboard.Group group) {
        if (requestId == state.dashboard().requestId()) {
            setDashboard(state.dashboard().withDone(group, now()));
        }
    }

    /** GitHub's facts and the clone have been read: the details half of a repository load is done. */
    public void onRepoDone(long requestId) {
        if (isCurrent(requestId)) {
            setOpen(state.open().withProgress(state.open().progress().done(OpenRepo.Part.DETAILS, now())));
        }
    }

    /** Both lists of the repository have given their last answer. */
    public void onWorkDone(long requestId) {
        if (isCurrentLists(requestId)) {
            OpenRepo open = state.open().withProgress(state.open().progress().done(OpenRepo.Part.LISTS, now()));
            RepoWork work = open.work();
            // A marked item GitHub no longer lists (merged or closed elsewhere) must not be acted on unseen
            if (work.pulls().items() instanceof Items.Ready
                    && work.issues().items() instanceof Items.Ready
                    && work.bulk().running().isEmpty()) {
                open = open.withWork(work.withBulk(work.bulk().retaining(item -> listed(work, item))));
            }
            setOpen(open);
        }
    }

    private static boolean listed(RepoWork work, WorkItem item) {
        // GitHub's search finds items past the ones a list holds: they are on screen beside them
        return Stream.of(work.pulls(), work.issues())
                .flatMap(pane -> Stream.concat(
                        pane.allRows().stream(),
                        pane.found().itemsFor(pane.filter().keyword()).stream()))
                .anyMatch(row -> Dashboard.Bulk.sameItem(row, item));
    }

    public void onPulls(long requestId, Items items) {
        if (isCurrentLists(requestId)) {
            setOpen(state.open().withWork(state.open().work().withPulls(items, now())));
            showDecisions(items);
        }
    }

    /** The dashboard rows take the review decisions and checks a fresh list has: an approval here changes them there. */
    private void showDecisions(Items items) {
        if (items instanceof Items.Ready ready) {
            setDashboard(state.dashboard().withDecisions(ready.items()));
            showInSearch(Dashboard.decided(ready.items()));
        }
    }

    public void onIssues(long requestId, Items items) {
        if (isCurrentLists(requestId)) {
            setOpen(state.open().withWork(state.open().work().withIssues(items, now())));
        }
    }

    /**
     * The pages after the ones a list held: added at its end, the cursor where it was. Pages read for an earlier read of
     * the lists are dropped, since a refresh or a change of scope has replaced what they continue; a failure says why
     * on the status line, and the next move near the end asks again.
     */
    public void onMoreWork(long requestId, long listsId, boolean pullRequests, Items items) {
        OpenRepo open = state.open();
        if (open == null) {
            return;
        }
        RepoWork work = open.work();
        Pane pane = pullRequests ? work.pulls() : work.issues();
        if (pane.growing().isEmpty() || pane.growing().getAsLong() != requestId) {
            return;
        }
        Optional<Items.Ready> next =
                items instanceof Items.Ready ready && isCurrentLists(listsId) ? Optional.of(ready) : Optional.empty();
        Pane grown = pane.grown(requestId, next);
        OpenRepo changed = open.withWork(
                pullRequests ? work.withPanes(grown, work.issues()) : work.withPanes(work.pulls(), grown));
        if (items instanceof Items.Failed failed) {
            changed = changed.withNote(Optional.of(Note.refused(
                    "Cannot read more " + (pullRequests ? "pull requests" : "issues") + ": " + failed.message())));
        }
        setOpen(changed);
    }

    private Effect load() {
        PickerState picker = state.picker().withLoad(state.picker().requestId() + 1);
        setPicker(picker);
        return new Effect.Load(picker.requestId(), picker.root(), picker.scope());
    }

    /** The repository list read again after a change made from it: what it shows stays until the answers come. */
    private Effect reloadList() {
        PickerState picker = state.picker().withReload(state.picker().requestId() + 1);
        setPicker(picker);
        return new Effect.Load(picker.requestId(), picker.root(), picker.scope());
    }

    /**
     * An answer for the list on screen; one read again keeps the cursor on its repository. While the list is first
     * read, a cursor moved off the first repository stays on its repository too, as pages arrive and reorder the rows.
     */
    private void answerList(UnaryOperator<PickerState> change) {
        PickerState before = state.picker();
        PickerState next = change.apply(before);
        boolean anchored = switch (before.remote().orElse(null)) {
            case RepoListing.Listed _ -> true;
            case RepoListing.Partial _ -> movedOffFirst(before);
            case null, default -> false;
        };
        setPicker(anchored ? next.anchoredTo(before) : next);
    }

    /** Whether the cursor of the list is on a repository other than its first. */
    private static boolean movedOffFirst(PickerState picker) {
        List<PickerState.Row> rows = picker.rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index) instanceof PickerState.Row.Item) {
                return picker.clampedCursor() != index;
            }
        }
        return false;
    }

    /** Loads the dashboard. Items already on screen stay until the new results replace them. */
    private Effect loadDashboard(boolean refresh) {
        long id = nextId();
        setDashboard(state.dashboard().withRequest(id));
        return new Effect.LoadDashboard(id, state.dashboard().context().owner(), refresh);
    }

    private List<Optional<String>> contextOptions() {
        return state.dashboard()
                .context()
                .options(state.picker().login(), state.picker().organisations());
    }

    /** The context popup takes every key while it is open; a login is typed through {@link #type}. */
    private Effect contextCommand(Command command) {
        Dashboard dashboard = state.dashboard();
        DashboardContext.Chooser chooser = dashboard.context().chooser().orElseThrow();
        switch (command) {
            case QUIT -> {
                return Effect.QUIT;
            }
            case MOVE_UP -> setDashboard(dashboard.withChooser(Optional.of(chooser.moved(contextOptions(), -1))));
            case MOVE_DOWN -> setDashboard(dashboard.withChooser(Optional.of(chooser.moved(contextOptions(), 1))));
            case BACKSPACE -> {
                if (!chooser.login().isEmpty()) {
                    setDashboard(dashboard.withChooser(Optional.of(chooser.typed(erasedFrom(chooser.login())))));
                }
            }
            case CLOSE_OVERLAY ->
                setDashboard(dashboard.withChooser(
                        chooser.login().isEmpty() ? Optional.empty() : Optional.of(chooser.typed(""))));
            case OPEN -> {
                return chooseDashboardContext(dashboard, chooser);
            }
            default -> {}
        }
        return Effect.NONE;
    }

    /** Enter in the context popup: the login typed, or the option under the cursor. The one shown is not read again. */
    private Effect chooseDashboardContext(Dashboard dashboard, DashboardContext.Chooser chooser) {
        String login = chooser.login();
        if (!login.isEmpty() && RepoRef.parse(login + "/x").isEmpty()) {
            setDashboard(dashboard.withChooser(Optional.of(chooser.refused("Not a valid login"))));
            return Effect.NONE;
        }
        Optional<String> owner = login.isEmpty() ? chooser.at() : Optional.of(login);
        if (dashboard.context().shows(owner)) {
            setDashboard(dashboard.withChooser(Optional.empty()));
            return Effect.NONE;
        }
        setDashboard(dashboard.withOwner(owner));
        return loadDashboard(dashboard.context().edited());
    }

    /** Changes scope and loads it. Clears the filter: it was typed for the old scope. */
    private Effect changeScope(RepoScope scope) {
        PickerState picker = state.picker().withScope(scope).withContext(Context.closed());
        setPicker(picker.withFilter("", false, 0));
        return load();
    }

    private Effect chooseInContext() {
        PickerState picker = state.picker();
        Context context = picker.context();
        if (context.confirmEverything()) {
            return changeScope(new RepoScope.Everything());
        }
        if (!context.slug().isEmpty()) {
            if (RepoRef.parse(context.slug() + "/x").isEmpty()) {
                setPicker(picker.withContext(
                        new Context(true, context.cursor(), context.slug(), "Not a valid login", false)));
                return Effect.NONE;
            }
            return changeScope(new RepoScope.Owner(context.slug()));
        }
        List<RepoScope> options = picker.options();
        RepoScope chosen = options.get(Math.min(Math.max(context.cursor(), 0), options.size() - 1));
        if (chosen instanceof RepoScope.Everything) {
            setPicker(picker.withContext(new Context(true, context.cursor(), "", "", true)));
            return Effect.NONE;
        }
        return changeScope(chosen);
    }

    /** Folding from a repository moves the cursor to its heading, which stays where it is. */
    private Effect fold(boolean folding) {
        if (onFiles()) {
            FileTree files = state.open().work().files();
            setFiles(folding ? files.folded() : files.unfolded());
            return Effect.NONE;
        }
        if (state.screen() != Screen.PICKER || state.picker().context().open()) {
            return Effect.NONE;
        }
        PickerState picker = state.picker();
        Optional<PickerState.Row> row = picker.cursorRow();
        if (row.isEmpty()) {
            return Effect.NONE;
        }
        String group = switch (row.get()) {
            case PickerState.Row.Header header -> header.group();
            case PickerState.Row.Item item -> item.entry().group();
        };
        if (!folding && !(row.get() instanceof PickerState.Row.Header header && header.folded())) {
            return Effect.NONE;
        }
        Set<String> folded = new HashSet<>(picker.folded());
        if (folding) {
            folded.add(group);
        } else {
            folded.remove(group);
        }
        PickerState next = picker.withFolded(folded);
        int cursor =
                row.get() instanceof PickerState.Row.Item && folding ? next.headerIndex(group) : picker.clampedCursor();
        setPicker(next.withCursor(cursor));
        return Effect.NONE;
    }

    /** PgUp and PgDn page through a list; on the dashboard, whose tiles are short, they move to another tile. */
    private Effect page(int direction, int pageRows) {
        if (state.screen() == Screen.DASHBOARD) {
            setDashboard(state.dashboard().movedTile(direction));
            return Effect.NONE;
        }
        return move(direction * pageRows);
    }

    /**
     * Moves the selection on whichever list is on screen: the picker, the dashboard or a repository tab. A filter being
     * typed stops taking text, so the next key acts on the item the cursor reached.
     */
    private Effect move(int delta) {
        stopTyping();
        return switch (state.screen()) {
            case PICKER -> movePicker(delta);
            case PROFILE -> throw new IllegalStateException();
            case AGENTS -> agents.moveAgents(delta);
            case DASHBOARD -> {
                setDashboard(state.dashboard().moved(delta));
                yield Effect.NONE;
            }
            case INBOX -> {
                setInbox(state.inbox().moved(delta));
                yield Effect.NONE;
            }
            case SEARCH -> moveSearch(delta);
            case FEED -> {
                setFeed(state.feed().moved(delta));
                yield Effect.NONE;
            }
            case REPOSITORY -> {
                RepoWork work = state.open().work();
                if (work.detailOpen()) {
                    updateDetail(detail -> detail.moved(delta));
                } else if (work.section() != Section.OVERVIEW) {
                    setOpen(state.open().withWork(work.moved(delta)));
                    yield switch (work.section()) {
                        case RELEASES -> growReleases();
                        case DISCUSSIONS -> discussions.grow();
                        case AGENTS -> agents.moveAgents(delta);
                        case OVERVIEW, PULLS, ISSUES, ACTIONS -> growList();
                    };
                } else {
                    setOpen(state.open().withWork(work.withFiles(work.files().moved(delta))));
                }
                yield Effect.NONE;
            }
        };
    }

    private Effect movePicker(int delta) {
        PickerState picker = state.picker();
        if (picker.context().open()) {
            Context context = picker.context();
            int last = picker.options().size() - 1;
            int next = Math.min(Math.max(context.cursor() + delta, 0), last);
            setPicker(picker.withContext(new Context(true, next, context.slug(), "", false)));
            return Effect.NONE;
        }
        int size = picker.rows().size();
        if (size == 0) {
            return Effect.NONE;
        }
        int next = Math.min(Math.max(picker.clampedCursor() + delta, 0), size - 1);
        setPicker(picker.withCursor(next));
        return Effect.NONE;
    }

    /** The key d: the dashboard becomes the home, and its searches run the first time it is shown. */
    private Effect showDashboard() {
        if (state.screen() == Screen.PICKER && state.picker().context().open()) {
            return Effect.NONE;
        }
        state = new AppState(
                Screen.DASHBOARD,
                Screen.DASHBOARD,
                state.open(),
                state.picker(),
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                state.help());
        return state.dashboard().loaded() ? Effect.NONE : loadDashboard(false);
    }

    private Effect showPicker() {
        if (state.screen() != Screen.PICKER) {
            state = new AppState(
                    Screen.PICKER,
                    Screen.PICKER,
                    state.open(),
                    state.picker(),
                    state.dashboard(),
                    state.inbox(),
                    state.feed(),
                    state.search(),
                    KeyHelp.CLOSED);
        }
        return Effect.NONE;
    }

    /**
     * Tab and Shift+Tab move along the tab strip in the header: the start pages, or the tabs of the open
     * repository. On a pull request, they first leave it for those tabs, as Esc does without going home. Nothing moves
     * while a dialog or the help is open, so a stray Tab never hides what is asked.
     */
    private Effect cycleTab(boolean forward) {
        if (state.helpVisible()) {
            return Effect.NONE;
        }
        return switch (state.screen()) {
            case REPOSITORY -> {
                if (proposalWaits()) {
                    yield Effect.NONE;
                }
                if (state.open().work().detailOpen()) {
                    DetailScreen detail = state.open().work().detail().orElseThrow();
                    if (detail.proposed().isPresent() || detail.shownPopup().isPresent()) {
                        yield Effect.NONE;
                    }
                    if (detail.running().isPresent()) {
                        updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
                        yield Effect.NONE;
                    }
                    if (warnsOfPending(detail)) {
                        yield Effect.NONE;
                    }
                    OpenRepo open = state.open();
                    setOpen(open.withWork(open.work().withPull(Optional.empty()).withIssue(Optional.empty())));
                    yield Effect.NONE;
                }
                Section section = state.open().work().section();
                List<Section> shown = Section.shown(state.open().info());
                yield selectTab(forward ? section.next(shown) : section.previous(shown));
            }
            case SEARCH -> forward ? showInbox() : showDashboard();
            case DASHBOARD -> forward ? showSearch() : showPicker();
            case INBOX -> forward ? showFeed() : showSearch();
            case FEED -> forward ? agents.showAgents(Optional.empty()) : showInbox();
            case PROFILE -> throw new IllegalStateException();
            case AGENTS -> forward ? showPicker() : showFeed();
            case PICKER ->
                state.picker().context().open()
                        ? Effect.NONE
                        : forward ? showDashboard() : agents.showAgents(Optional.empty());
        };
    }

    /**
     * The keys 1 to 6: the tabs of the open repository. Elsewhere they do nothing, nor does 6 where no discussions are
     * enabled, and only Tab or Shift+Tab reaches the agents tab. The actions, releases and discussions tabs read their lists the first time they are shown.
     */
    private Effect selectTab(Section section) {
        if (state.screen() == Screen.REPOSITORY
                && !state.open().work().detailOpen()
                && !proposalWaits()
                && Section.shown(state.open().info()).contains(section)) {
            setOpen(state.open().withWork(state.open().work().withSection(section)));
            if (section == Section.ACTIONS && !state.open().work().actions().asked()) {
                return loadRuns();
            }
            if (section == Section.RELEASES && !state.open().work().releases().asked()) {
                return loadReleases();
            }
            if (section == Section.DISCUSSIONS) {
                return discussions.shown();
            }
            if (section == Section.AGENTS) {
                // Opening the repository looked for the runs already: r does it again
                agents.tabChosen();
            }
        }
        return Effect.NONE;
    }

    private Effect open() {
        Optional<Effect> search = searchOnEnter();
        if (search.isPresent()) {
            return search.get();
        }
        stopTyping();
        return switch (state.screen()) {
            case REPOSITORY -> openFromRepository();
            case PROFILE -> throw new IllegalStateException();
            case AGENTS -> agents.openAnswer();
            case DASHBOARD -> openFromDashboard();
            case INBOX -> openFromInbox();
            case SEARCH -> openResult();
            case FEED -> openFromFeed();
            case PICKER -> openFromPicker();
        };
    }

    /**
     * Enter while the keyword of the pull requests or issues tab is typed, on a list that holds only the newest part of
     * GitHub's: typing ends, and GitHub's search is asked for the keyword instead of opening the item under the cursor.
     */
    private Optional<Effect> searchOnEnter() {
        if (state.screen() == Screen.PICKER) {
            return searchReposOnEnter();
        }
        if (state.screen() != Screen.REPOSITORY) {
            return Optional.empty();
        }
        RepoWork work = state.open().work();
        if (discussions.onTab()
                && work.discussions().filter().typing()
                && work.discussions().wantsSearch()) {
            return Optional.of(discussions.searchOnEnter());
        }
        if (work.detailOpen() || !work.onItemList() || work.bulk().proposed().isPresent()) {
            return Optional.empty();
        }
        boolean pullRequests = work.section() == Section.PULLS;
        Pane pane = pullRequests ? work.pulls() : work.issues();
        if (!pane.filter().typing() || !pane.wantsSearch()) {
            return Optional.empty();
        }
        stopTyping();
        // The same keyword again reads as far as was scrolled, so its rows stay where they were
        int pages = pane.found().answers(pane.filter().keyword())
                ? Math.max(1, pane.found().pages())
                : 1;
        return Optional.of(searchList(pullRequests, pages));
    }

    /**
     * Enter while the filter of the repository list is typed: typing ends, and GitHub's repository search is asked for
     * the filter instead of opening the repository under the cursor, so a repository outside the scope can be found.
     */
    private Optional<Effect> searchReposOnEnter() {
        PickerState picker = state.picker();
        if (!picker.wantsSearch()) {
            return Optional.empty();
        }
        stopTyping();
        long id = nextId();
        setPicker(state.picker().withSearch(picker.search().searching(picker.filter(), id)));
        return Optional.of(new Effect.SearchRepos(id, PickerSearch.terms(picker.filter())));
    }

    /**
     * What GitHub's repository search found for the filter, unless a newer search replaced it. The cursor stays on the
     * repository it was on, or goes to the first one when it was on none.
     */
    public void onRepoSearch(long requestId, FoundRepos found) {
        answerSearch(state.picker().search().answered(requestId, found));
    }

    /** GitHub's repository search failed: the list keeps its own matches and says why. */
    public void onRepoSearchFailed(long requestId, String message) {
        answerSearch(state.picker().search().failed(requestId, message));
    }

    private void answerSearch(PickerSearch search) {
        PickerState before = state.picker();
        if (search == before.search()) {
            return;
        }
        PickerState next = before.withSearch(search).anchoredTo(before);
        if (next.selected().isEmpty()) {
            List<PickerState.Row> rows = next.rows();
            for (int index = 0; index < rows.size(); index++) {
                if (rows.get(index) instanceof PickerState.Row.Item) {
                    next = next.withCursor(index);
                    break;
                }
            }
        }
        setPicker(next);
    }

    /** Asks GitHub's search for the first {@code pages} pages of what it finds for the keyword of a tab. */
    private Effect searchList(boolean pullRequests, int pages) {
        OpenRepo open = state.open();
        RepoWork work = open.work();
        Pane pane = pullRequests ? work.pulls() : work.issues();
        long id = nextId();
        Pane searching = pane.searching(id);
        setOpen(open.withWork(
                pullRequests ? work.withPanes(searching, work.issues()) : work.withPanes(work.pulls(), searching)));
        return new Effect.SearchWork(id, open.repo(), pullRequests, searchTerms(pane, pullRequests), 1, pages);
    }

    /** The keyword of a tab as GitHub search terms, in the repository and the state the tab lists. */
    private String searchTerms(Pane pane, boolean pullRequests) {
        RepoWork work = state.open().work();
        return RepoSearch.terms(
                pane.filter().keyword(),
                state.open().repo(),
                pullRequests,
                pullRequests ? work.closedPulls() : work.closedIssues());
    }

    /**
     * The next page of what GitHub's search found for the keyword of the tab on screen, when its cursor nears the end
     * of the rows and GitHub found more: while what it found shows, the list grows by it rather than by its own pages.
     */
    private Optional<Effect> growFound(boolean pullRequests) {
        RepoWork work = state.open().work();
        Pane pane = pullRequests ? work.pulls() : work.issues();
        if (!pane.wantsMoreFound()) {
            return Optional.empty();
        }
        long id = nextId();
        Pane growing = pane.growingFound(id);
        setOpen(state.open()
                .withWork(
                        pullRequests ? work.withPanes(growing, work.issues()) : work.withPanes(work.pulls(), growing)));
        return Optional.of(new Effect.SearchWork(
                id,
                state.open().repo(),
                pullRequests,
                searchTerms(pane, pullRequests),
                pane.found().pages() + 1,
                1));
    }

    /**
     * GitHub's search asked again for each tab that shows what it found for its keyword, as its list is read again: the
     * found items stay until the answer replaces them.
     */
    private List<Effect> searchesAgain(boolean pulls, boolean issues, boolean sameDepth) {
        List<Effect> effects = new ArrayList<>();
        RepoWork work = state.open().work();
        if (pulls && work.pulls().found().answers(work.pulls().filter().keyword())) {
            effects.add(searchList(
                    true, sameDepth ? Math.max(1, work.pulls().found().pages()) : 1));
        }
        if (issues && work.issues().found().answers(work.issues().filter().keyword())) {
            effects.add(searchList(
                    false, sameDepth ? Math.max(1, work.issues().found().pages()) : 1));
        }
        return effects;
    }

    /**
     * What GitHub's search found for the keyword of a tab, unless a newer search replaced it: a new search from its
     * first page, or the pages after what was found, added at the end. A failed search stays on the tab, where the list
     * still shows the items it holds that match; a failed read of more pages says why on the status line, and the next
     * move near the end asks again.
     */
    public void onSearchWork(long requestId, boolean pullRequests, int from, Items answer) {
        OpenRepo open = state.open();
        if (open == null) {
            return;
        }
        RepoWork work = open.work();
        Pane pane = pullRequests ? work.pulls() : work.issues();
        boolean more = from > 1;
        if (more && (pane.found().growing().isEmpty() || pane.found().growing().getAsLong() != requestId)) {
            return;
        }
        Pane next = more ? pane.grownFound(requestId, answer) : pane.searched(requestId, answer);
        OpenRepo changed =
                open.withWork(pullRequests ? work.withPanes(next, work.issues()) : work.withPanes(work.pulls(), next));
        if (more && answer instanceof Items.Failed failed) {
            changed = changed.withNote(Optional.of(Note.refused("Cannot search GitHub further: " + failed.message())));
        }
        setOpen(changed);
    }

    /** Enter on a repository tab: opens the selected pull request, or confirms what is proposed. Never starts a write. */
    private Effect openFromRepository() {
        RepoWork work = state.open().work();
        if (work.pull().isPresent()) {
            return confirmPull();
        }
        if (work.issue().isPresent()) {
            return confirmIssue();
        }
        return switch (work.section()) {
            case OVERVIEW -> {
                if (state.open().proposed().isPresent()) {
                    yield confirm();
                }
                Optional<FileTree.Row> row = work.files().selected();
                if (row.isPresent() && !row.get().node().directory()) {
                    yield openFile(row.get().node().path());
                }
                setFiles(work.files().toggled());
                yield Effect.NONE;
            }
            case PULLS -> work.bulk().proposed().isPresent() ? confirmRepoBulk() : openPull();
            case ISSUES -> work.bulk().proposed().isPresent() ? confirmRepoBulk() : openIssue();
            case ACTIONS -> openRun();
            case RELEASES -> openRelease();
            case AGENTS -> agents.openAnswer();
            case DISCUSSIONS -> discussions.openSelected();
        };
    }

    private Effect openProfileEntry() {
        var target = profiles.page.selected();
        if (target == null || changeRunsInOpenRepo()) return Effect.NONE;
        profiles.leave(state, target.screen());
        if (target.screen() == Screen.PROFILE) return profiles.show(nextId(), target.name());
        var picker = state.picker().withContext(Context.closed());
        if (target.screen() == Screen.PICKER) {
            state = new AppState(
                    Screen.PICKER,
                    Screen.PICKER,
                    null,
                    picker,
                    state.dashboard(),
                    state.inbox(),
                    state.feed(),
                    state.search(),
                    KeyHelp.CLOSED);
            return changeScope(new RepoScope.Owner(target.name()));
        }
        var repo = RepoRef.parse(target.name()).orElseThrow();
        state = new AppState(
                Screen.REPOSITORY,
                Screen.PICKER,
                OpenRepo.of(repo, localClone(repo), cloneRoot),
                picker,
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        return reloadRepo();
    }

    private Effect openFromPicker() {
        PickerState picker = state.picker();
        if (picker.context().open()) {
            return chooseInContext();
        }
        if (picker.cursorRow().filter(PickerState.Row.Header.class::isInstance).isPresent()) {
            PickerState.Row.Header header =
                    (PickerState.Row.Header) picker.cursorRow().get();
            return fold(!header.folded());
        }
        Optional<Entry> selected = picker.selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        if (changeRunsInOpenRepo()) {
            return Effect.NONE;
        }
        Entry entry = selected.get();
        OpenRepo open = OpenRepo.of(entry.repo(), entry.path(), cloneRoot);
        state = new AppState(
                Screen.REPOSITORY,
                Screen.PICKER,
                open,
                picker.withFilter(picker.filter(), false, picker.clampedCursor()),
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        return reloadRepo();
    }

    /**
     * Enter on the dashboard: confirms a bulk change when one is proposed. Otherwise opens the selected item: a pull
     * request straight on its screen, an issue on its repository's issues tab.
     */
    private Effect openFromDashboard() {
        if (state.dashboard().bulk().proposed().isPresent()) {
            return confirmBulk();
        }
        Optional<Dashboard.Row> row = state.dashboard().selected();
        if (row.isEmpty()) {
            return Effect.NONE;
        }
        if (changeRunsInOpenRepo()) {
            return refuseBulk(WAIT);
        }
        WorkItem item = row.get().item();
        return openDetail(item.repo(), item.number(), item.kind() == WorkItem.Kind.PULL_REQUEST, Screen.DASHBOARD);
    }

    /**
     * Opens a pull request or an issue on its own screen, from a home page, where Esc comes back. Its
     * repository replaces the open one.
     */
    private Effect openDetail(RepoRef repo, int number, boolean pull, Screen from) {
        RepoWork work = RepoWork.initial().withSection(pull ? Section.PULLS : Section.ISSUES);
        work = pull
                ? work.withPull(Optional.of(PullScreen.opening(number, true)))
                : work.withIssue(Optional.of(IssueScreen.opening(number, true)));
        PickerState picker = state.picker();
        OpenRepo open = OpenRepo.of(repo, localClone(repo), cloneRoot).withWork(work);
        state = new AppState(
                Screen.REPOSITORY,
                from,
                open,
                picker,
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        // reloadRepo also asks GitHub for the pull request or the issue, since the work now holds it
        return reloadRepo();
    }

    /**
     * The clone of {@code repo} the scan found, if any: one that opens on it, else one with another remote that names
     * it, as a fork's clone names its parent. The clone gh-luna was started in counts even when the scan missed it.
     */
    private Optional<Path> localClone(RepoRef repo) {
        List<LocalClone> locals = state.picker().locals();
        return locals.stream()
                .filter(clone -> clone.repo().equals(repo))
                .findFirst()
                .or(() -> locals.stream().filter(clone -> clone.names(repo)).findFirst())
                .or(() -> enclosing.filter(clone -> clone.names(repo)))
                .map(LocalClone::path);
    }

    /**
     * Whether a change runs in the open repository. Its result is matched by an id the open repository holds, so
     * opening another one meanwhile would drop it.
     */
    private boolean changeRunsInOpenRepo() {
        OpenRepo open = state.open();
        return open != null && detailBusy(open);
    }

    /**
     * The key o: opens on GitHub what the screen shows or selects: the repository under the cursor in the list, the
     * repository itself on its overview, the pull request, issue, run or release under the cursor elsewhere. Nothing
     * changes on GitHub.
     */
    private Effect openInBrowser() {
        Optional<String> url = switch (state.screen()) {
            case DASHBOARD -> state.dashboard().selected().map(row -> row.item().url());
            case INBOX -> state.inbox().selected().map(Notification::url);
            case PROFILE -> throw new IllegalStateException();
            case AGENTS -> agentUrl();
            case SEARCH ->
                state.search().code().shown()
                        ? state.search().code().selected().map(row -> row.file().url())
                        : state.search().selected().map(WorkItem::url);
            case FEED -> state.feed().selected().map(group -> group.newest().url());
            case REPOSITORY -> state.agentsTab().isPresent() ? agentUrl() : openedUrl(state.open());
            case PICKER ->
                pickedRepository()
                        .map(entry -> "https://github.com/" + entry.repo().fullName());
        };
        return url.filter(link -> !link.isBlank())
                .<Effect>map(Effect.OpenUrl::new)
                .orElse(Effect.NONE);
    }

    private Optional<String> agentUrl() {
        return agents.runs().selectedRow().map(row -> switch (row) {
            case AgentQuestion run -> "https://github.com/" + run.subject();
            case ResumedRow resumed -> "https://github.com/" + resumed.subject();
            case CloudRow cloud -> cloud.run().url();
        });
    }

    private static Optional<String> openedUrl(OpenRepo open) {
        RepoWork work = open.work();
        if (work.pull().isPresent()) {
            return work.pull().get().detail().map(detail -> detail.pull().url());
        }
        if (work.issue().isPresent()) {
            return work.issue().get().head().map(Issue::url);
        }
        return switch (work.section()) {
            case OVERVIEW, AGENTS ->
                Optional.of("https://github.com/" + open.repo().fullName());
            case PULLS -> work.pulls().selected().map(WorkItem::url);
            case ISSUES -> work.issues().selected().map(WorkItem::url);
            case ACTIONS -> work.actions().selected().map(WorkflowRun::url);
            case RELEASES -> work.releases().selected().map(Release::url);
            case DISCUSSIONS -> Optional.of(DiscussionModel.url(open));
        };
    }

    /** The browser could not be started: the link is shown, so the user can open it by hand. */
    public void onBrowserFailure(String message) {
        showNote(Note.refused(message));
    }

    /** Shows a note on the screen on view: in its status line, or on the pull request or issue open. */
    private void showNote(Note note) {
        if (state.screen() == Screen.DASHBOARD) {
            Dashboard dashboard = state.dashboard();
            setDashboard(dashboard.withBulk(dashboard.bulk().withNote(Optional.of(note))));
        } else if (state.screen() == Screen.INBOX) {
            Inbox inbox = state.inbox();
            setInbox(inbox.withTriage(inbox.triage().withNote(Optional.of(note))));
        } else if (state.screen() == Screen.FEED) {
            setFeed(state.feed().withNote(Optional.of(note)));
        } else if (state.screen() == Screen.SEARCH) {
            state = state.withSearch(state.search().withNote(Optional.of(note)));
        } else if (state.screen() == Screen.REPOSITORY && state.open().work().detailOpen()) {
            updateDetail(detail -> detail.withNote(Optional.of(note)));
        } else if (state.agentsTab().isPresent()) {
            agents.setAgentList(agents.list().withNote(Optional.of(note)));
        } else if (state.screen() == Screen.REPOSITORY) {
            setOpen(state.open().withNote(Optional.of(note)));
        }
    }

    /** Space marks or unmarks the item under the cursor for a bulk change. */
    private Effect toggleMark() {
        if (state.screen() == Screen.PICKER) {
            PickerState picker = state.picker();
            pickedRepository().ifPresent(entry -> setPicker(picker.toggled(entry.repo())));
            return Effect.NONE;
        }
        if (onItemList()) {
            listSelected().ifPresent(item -> setListBulk(listBulk().toggled(item)));
        }
        return Effect.NONE;
    }

    /**
     * x again while a close waits for Enter: an issue closes as not planned instead of completed, or the other way
     * round. A proposal that names no issue has no reason to change, so x proposes the close afresh as before.
     */
    private boolean switchCloseReason() {
        if (onHomeItemList()) {
            Optional<Dashboard.Bulk> next = switchedReason(listBulk());
            next.ifPresent(this::setListBulk);
            return next.isPresent();
        }
        if (state.screen() != Screen.REPOSITORY) {
            return false;
        }
        OpenRepo open = state.open();
        if (open.work().issue().isPresent()) {
            IssueScreen issue = open.work().issue().get();
            Optional<PullOperation> proposed = issue.proposed().filter(PullOperation::closes);
            if (proposed.isEmpty()) {
                return false;
            }
            if (proposed.get() == PullOperation.CLOSE_NOT_PLANNED
                    && issue.linked().isPresent()) {
                // A duplicate needs the original: the relationships popup asks for it, then proposes the close
                updateIssue(screen -> screen.withProposed(Optional.empty())
                        .withPopup(Optional.of(PullPopup.Relations.of()
                                .withAdd(Optional.of(PullPopup.Relations.Add.of(Linked.Relation.DUPLICATE_OF))))));
                return true;
            }
            updateIssue(screen -> screen.withProposed(Optional.of(proposed.get().otherReason())));
            return true;
        }
        if (open.work().detailOpen()) {
            return false;
        }
        Optional<Dashboard.Bulk> next = switchedReason(open.work().bulk());
        next.ifPresent(bulk -> setOpen(open.withWork(open.work().withBulk(bulk))));
        return next.isPresent();
    }

    private static Optional<Dashboard.Bulk> switchedReason(Dashboard.Bulk bulk) {
        return bulk.proposed()
                .filter(proposal -> proposal.operation().closes())
                .filter(proposal -> proposal.items().stream().anyMatch(item -> item.kind() == WorkItem.Kind.ISSUE))
                .map(proposal -> bulk.proposing(proposal.operation().otherReason(), proposal.items()));
    }

    /** The marks that count on the repository tab on screen: pull requests on the pull requests tab, issues on the other. */
    private List<WorkItem> repoMarks() {
        RepoWork work = state.open().work();
        WorkItem.Kind kind = work.section() == Section.ISSUES ? WorkItem.Kind.ISSUE : WorkItem.Kind.PULL_REQUEST;
        return work.bulk().marked().stream().filter(item -> item.kind() == kind).toList();
    }

    /**
     * The key c on the pull requests or the issues tab: lists closed (and merged) items too, or open ones only again. Each
     * tab keeps its own choice. The lists are read again; what is on screen stays until the answer arrives.
     */
    private Effect toggleClosed() {
        OpenRepo open = state.open();
        if (open.work().bulk().proposed().isPresent()
                || open.work().bulk().running().isPresent()) {
            return Effect.NONE;
        }
        RepoWork work = open.work();
        boolean issues = work.section() == Section.ISSUES;
        setOpen(open.withWork(
                issues ? work.withClosedIssues(!work.closedIssues()) : work.withClosedPulls(!work.closedPulls())));
        // The other list keeps the pages it holds; the one toggled is another list, read from its first pages. Nothing
        // changed on GitHub, so each list shows its saved copy and its pages as they arrive, not all at the end
        // What GitHub's search found was for the other state: it is asked again with the list
        List<Effect> effects = new ArrayList<>(List.of(loadWork(
                issues ? pagesRead(work.pulls()) : WorkClient.FIRST_PAGES,
                issues ? WorkClient.FIRST_PAGES : pagesRead(work.issues()),
                false)));
        effects.addAll(searchesAgain(!issues, issues, false));
        return Effect.all(effects);
    }

    private boolean repoIssueList() {
        return state.screen() == Screen.REPOSITORY
                && state.open().work().section() == Section.ISSUES
                && !state.open().work().detailOpen();
    }

    /**
     * x on the pull requests or issues tab, as on the dashboard: proposes closing the marked items, or the one under the
     * cursor when nothing is marked, for Enter to confirm. x again on a proposal that names an issue closes it as not
     * planned. On closed items, x reopens them instead.
     */
    private Effect proposeRepoClose() {
        OpenRepo open = state.open();
        if (open.work().bulk().running().isPresent()) {
            return refuseRepoBulk(WAIT);
        }
        List<WorkItem> marked = repoMarks();
        if (!marked.isEmpty()) {
            return proposeRepoOn(closeOrReopen(marked), marked);
        }
        Optional<WorkItem> item = open.work().pane().flatMap(Pane::selected);
        if (item.isEmpty()) {
            return refuseRepoBulk("Nothing selected");
        }
        if (item.get().state() == WorkItem.State.MERGED) {
            return refuseRepoBulk("#" + item.get().number() + " is already merged");
        }
        return proposeRepoOn(closeOrReopen(List.of(item.get())), List.of(item.get()));
    }

    /** x reopens the items when every one is closed without a merge, and closes them otherwise. */
    private static PullOperation closeOrReopen(List<WorkItem> items) {
        return items.stream().allMatch(item -> item.state() == WorkItem.State.CLOSED)
                ? PullOperation.REOPEN
                : PullOperation.CLOSE;
    }

    /**
     * x on a pull request or an issue screen: a closed one is reopened, a merged pull request is reverted by a new one,
     * any other is closed.
     */
    private PullOperation detailCloseOrReopen() {
        RepoWork work = state.open().work();
        Optional<WorkItem.State> shown = issueOpen()
                ? work.issue().flatMap(IssueScreen::head).map(Issue::state)
                : work.pull()
                        .flatMap(PullScreen::detail)
                        .map(detail -> detail.pull().state());
        return switch (shown.orElse(WorkItem.State.OPEN)) {
            case CLOSED -> PullOperation.REOPEN;
            case MERGED -> PullOperation.REVERT;
            case OPEN -> PullOperation.CLOSE;
        };
    }

    /**
     * x on the dashboard or the search: closes the marked pull requests and issues, or the item under the cursor when nothing is
     * marked. A pull request closes without merging, an issue as completed, or as not planned after x again.
     */
    private Effect proposeClose() {
        Dashboard.Bulk bulk = listBulk();
        if (bulk.running().isPresent()) {
            return refuseBulk(WAIT);
        }
        if (!bulk.marked().isEmpty()) {
            return proposeOn(closeOrReopen(bulk.marked()), bulk.marked());
        }
        List<WorkItem> item = listSelected().stream().toList();
        return item.isEmpty() ? refuseBulk("Nothing selected") : proposeOn(closeOrReopen(item), item);
    }

    private boolean repoPullList() {
        return state.screen() == Screen.REPOSITORY
                && state.open().work().section() == Section.PULLS
                && state.open().work().pull().isEmpty();
    }

    /**
     * a, m or A on the dashboard or the search: proposes the change on every marked pull request, or on the one under the cursor when
     * nothing is marked, for Enter to confirm.
     */
    private Effect proposeBulk(PullOperation operation) {
        Dashboard.Bulk bulk = listBulk();
        if (bulk.running().isPresent()) {
            return refuseBulk(WAIT);
        }
        if (bulk.marked().isEmpty()) {
            Optional<WorkItem> item = listSelected();
            if (item.isEmpty()) {
                return refuseBulk("Nothing selected");
            }
            Optional<String> refusal = cursorRefusal(item.get(), operation);
            return refusal.map(this::refuseBulk).orElseGet(() -> proposeOn(operation, List.of(item.get())));
        }
        if (bulk.marked().stream().anyMatch(item -> item.kind() != WorkItem.Kind.PULL_REQUEST)) {
            return refuseBulk(operation.label() + " is for pull requests: unmark the issues first");
        }
        return proposeOn(operation, bulk.marked());
    }

    /**
     * A on the dashboard or the search: withdraws the user's approval or change request on the marked pull requests, or on the one
     * under the cursor when nothing is marked. Enter confirms.
     */
    private Effect proposeWithdrawReview() {
        Dashboard.Bulk bulk = listBulk();
        if (bulk.running().isPresent()) {
            return refuseBulk(WAIT);
        }
        if (!bulk.marked().isEmpty()) {
            return proposeBulk(PullOperation.WITHDRAW_REVIEW);
        }
        Optional<WorkItem> selected = listSelected();
        if (selected.isEmpty()) {
            return refuseBulk("Nothing selected");
        }
        WorkItem item = selected.get();
        if (item.kind() != WorkItem.Kind.PULL_REQUEST) {
            return refuseBulk("#" + item.number() + " is an issue: only a pull request has a review");
        }
        return proposeOn(PullOperation.WITHDRAW_REVIEW, List.of(item));
    }

    /**
     * i or u on the dashboard or the search: assigns or unassigns the signed-in user on the marked items, or on the one under the cursor
     * when nothing is marked. Pull requests and issues alike. Enter confirms.
     */
    private Effect proposeAssignment(PullOperation operation) {
        Dashboard.Bulk bulk = listBulk();
        if (bulk.running().isPresent()) {
            return refuseBulk(WAIT);
        }
        if (!bulk.marked().isEmpty()) {
            return proposeOn(operation, bulk.marked());
        }
        Optional<WorkItem> selected = listSelected();
        if (selected.isEmpty()) {
            return refuseBulk("Nothing selected");
        }
        WorkItem item = selected.get();
        // A search result says who is assigned; on the dashboard, its tile does
        boolean onDashboard = state.screen() == Screen.DASHBOARD;
        Dashboard dashboard = state.dashboard();
        Optional<String> login = state.picker().login();
        boolean assigned = onDashboard
                ? dashboard.contains(Dashboard.Group.ASSIGNED, item)
                : login.filter(item::assigned).isPresent();
        boolean known =
                onDashboard ? dashboard.items(Dashboard.Group.ASSIGNED) instanceof Items.Ready : login.isPresent();
        if (operation == PullOperation.ASSIGN && assigned) {
            return refuseBulk("#" + item.number() + " is already assigned to you");
        }
        if (operation == PullOperation.UNASSIGN && known && !assigned) {
            return refuseBulk("You are not assigned to #" + item.number());
        }
        return proposeOn(operation, List.of(item));
    }

    private Effect proposeOn(PullOperation operation, List<WorkItem> items) {
        return setListBulk(listBulk().proposing(operation, items));
    }

    private Effect refuseBulk(String reason) {
        return setListBulk(listBulk().withNote(Optional.of(Note.refused(reason))));
    }

    /** Whether the screen is a list of pull requests or issues that bulk changes act on. */
    private boolean onItemList() {
        return onHomeItemList() || repoPullList() || repoIssueList();
    }

    /** The lists of every repository that bulk changes act on: the dashboard, and the search but for code. */
    private boolean onHomeItemList() {
        return state.screen() == Screen.DASHBOARD
                || state.screen() == Screen.SEARCH && !state.search().code().shown();
    }

    /** The marks and the change of the list on screen: the dashboard's, the search's or the repository tab's. */
    private Dashboard.Bulk listBulk() {
        return switch (state.screen()) {
            case DASHBOARD -> state.dashboard().bulk();
            case SEARCH -> state.search().bulk();
            default -> state.open().work().bulk();
        };
    }

    /** The marks a change on the list on screen acts on. */
    private List<WorkItem> listMarks() {
        return onHomeItemList() ? listBulk().marked() : repoMarks();
    }

    private Effect setListBulk(Dashboard.Bulk bulk) {
        if (state.screen() == Screen.DASHBOARD) {
            setDashboard(state.dashboard().withBulk(bulk));
        } else if (state.screen() == Screen.SEARCH) {
            state = state.withSearch(state.search().withBulk(bulk));
        } else {
            OpenRepo open = state.open();
            setOpen(open.withWork(open.work().withBulk(bulk)));
        }
        return Effect.NONE;
    }

    /**
     * l or I on the dashboard, the search or a repository tab: the label or assignee picker for the marked items, or the
     * one under the cursor when nothing is marked. Labels of several repositories are those all of them have; assignees
     * are of one repository, since each has its own users.
     */
    private Effect openBulkLabels(Picking picking) {
        Dashboard.Bulk bulk = listBulk();
        if (bulk.running().isPresent()) {
            return setListBulk(bulk.withNote(Optional.of(Note.refused(WAIT))));
        }
        List<WorkItem> items = listMarks();
        if (items.isEmpty()) {
            Optional<WorkItem> selected = listSelected();
            if (selected.isEmpty()) {
                return setListBulk(bulk.withNote(Optional.of(Note.refused("Nothing selected"))));
            }
            items = List.of(selected.get());
        }
        List<RepoRef> repos = BulkLabels.repos(items);
        if (repos.size() > 1 && picking != Picking.LABELS) {
            return setListBulk(bulk.withNote(Optional.of(
                    Note.refused("Assignees change in one repository at a time: mark items of one repository"))));
        }
        long id = nextId();
        setListBulk(new Dashboard.Bulk(
                        bulk.marked(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty())
                .withLabels(Optional.of(BulkLabels.loading(picking, id, items))));
        if (repos.size() > 1) {
            return new Effect.LoadCommonLabels(id, repos);
        }
        return picking == Picking.LABELS
                ? new Effect.LoadLabels(id, repos.getFirst())
                : new Effect.LoadAssignees(id, repos.getFirst());
    }

    /** The item under the cursor of the list on screen: the dashboard's focused tile, the search or the repository tab. */
    private Optional<WorkItem> listSelected() {
        return switch (state.screen()) {
            case DASHBOARD -> state.dashboard().selected().map(Dashboard.Row::item);
            case SEARCH -> state.search().selected();
            default -> state.open().work().pane().flatMap(Pane::selected);
        };
    }

    /**
     * t on the dashboard, the search or the pull requests tab: marks drafts ready for review, or converts pull requests to drafts.
     * It acts on the marked pull requests, or on the one under the cursor when nothing is marked. One proposal makes one
     * change, so the marks must be all drafts or all ready.
     */
    private Effect proposeListDraft() {
        Dashboard.Bulk bulk = listBulk();
        if (bulk.running().isPresent()) {
            return setListBulk(bulk.withNote(Optional.of(Note.refused(WAIT))));
        }
        List<WorkItem> items = listMarks();
        if (items.isEmpty()) {
            Optional<WorkItem> selected = listSelected();
            if (selected.isEmpty()) {
                return setListBulk(bulk.withNote(Optional.of(Note.refused("Nothing selected"))));
            }
            items = List.of(selected.get());
        }
        Optional<String> refusal = draftRefusal(items);
        if (refusal.isPresent()) {
            return setListBulk(bulk.withNote(Optional.of(Note.refused(refusal.get()))));
        }
        boolean drafts = items.stream().allMatch(WorkItem::draft);
        return setListBulk(bulk.proposing(drafts ? PullOperation.MARK_READY : PullOperation.CONVERT_TO_DRAFT, items));
    }

    /** Why t cannot change the draft state of these items, from what the list shows of them. */
    private static Optional<String> draftRefusal(List<WorkItem> items) {
        Optional<WorkItem> issue = items.stream()
                .filter(item -> item.kind() != WorkItem.Kind.PULL_REQUEST)
                .findFirst();
        if (issue.isPresent()) {
            return Optional.of(
                    items.size() == 1
                            ? "#" + issue.get().number() + " is an issue: only a pull request can be a draft"
                            : "Only a pull request can be a draft: unmark the issues first");
        }
        Optional<WorkItem> shut = items.stream()
                .filter(item -> item.state() != WorkItem.State.OPEN)
                .findFirst();
        if (shut.isPresent()) {
            return Optional.of("#" + shut.get().number() + " is already "
                    + (shut.get().state() == WorkItem.State.MERGED ? "merged" : "closed"));
        }
        boolean drafts = items.stream().anyMatch(WorkItem::draft);
        boolean ready = items.stream().anyMatch(item -> !item.draft());
        if (drafts && ready) {
            return Optional.of("Mark drafts only, or ready pull requests only: t turns one into the other");
        }
        return Optional.empty();
    }

    /**
     * The bulk label picker takes the keys while it is open. Enter proposes the labels ticked and taken off, which a
     * second Enter confirms; Esc on that proposal comes back here.
     */
    private Effect bulkLabelsCommand(BulkLabels labels, Command command) {
        int page = Math.max(1, AppView.readerRows(height) - 1);
        Dashboard.Bulk bulk = listBulk();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setListBulk(bulk.withLabels(Optional.of(labels.moved(-1))));
            case MOVE_DOWN -> setListBulk(bulk.withLabels(Optional.of(labels.moved(1))));
            case PAGE_UP -> setListBulk(bulk.withLabels(Optional.of(labels.moved(-page))));
            case PAGE_DOWN -> setListBulk(bulk.withLabels(Optional.of(labels.moved(page))));
            case HOME -> setListBulk(bulk.withLabels(Optional.of(labels.moved(-FAR))));
            case END -> setListBulk(bulk.withLabels(Optional.of(labels.moved(FAR))));
            case MARK -> setListBulk(bulk.withLabels(Optional.of(labels.toggled())));
            case CLOSE_OVERLAY -> setListBulk(bulk.withLabels(Optional.empty()));
            case OPEN -> {
                if (labels.available().isEmpty()) {
                    yield setListBulk(bulk.withLabels(Optional.empty()));
                }
                List<WorkItem> changed = labels.changed();
                if (changed.isEmpty()) {
                    yield setListBulk(bulk.withLabels(Optional.empty())
                            .withNote(Optional.of(
                                    Note.refused("The " + labels.picking().plural() + " are unchanged"))));
                }
                yield setListBulk(bulk.proposingLabels(labels.picking(), changed, labels.change()));
            }
            default -> Effect.NONE;
        };
    }

    /**
     * a, m or A on the pull requests tab: proposes the change on the marked pull requests, or on the one under the cursor
     * when nothing is marked, for Enter to confirm.
     */
    private Effect proposeRepoBulk(PullOperation operation) {
        if (state.open().work().bulk().running().isPresent()) {
            return refuseRepoBulk(WAIT);
        }
        List<WorkItem> marked = repoMarks();
        if (!marked.isEmpty()) {
            return proposeRepoOn(operation, marked);
        }
        Optional<WorkItem> item = state.open().work().pane().flatMap(Pane::selected);
        if (item.isEmpty()) {
            return refuseRepoBulk("Nothing selected");
        }
        Optional<String> refusal = cursorRefusal(item.get(), operation);
        return refusal.map(this::refuseRepoBulk).orElseGet(() -> proposeRepoOn(operation, List.of(item.get())));
    }

    /**
     * Why a pull request change cannot be proposed on the item under the cursor, from what the list shows of it. The run
     * reads each pull request again and checks the rest.
     */
    private static Optional<String> cursorRefusal(WorkItem item, PullOperation operation) {
        if (item.kind() != WorkItem.Kind.PULL_REQUEST) {
            return Optional.of("#" + item.number() + " is an issue: " + operation.label() + " is for pull requests");
        }
        if (item.state() != WorkItem.State.OPEN) {
            return Optional.of("#" + item.number() + " is already "
                    + (item.state() == WorkItem.State.MERGED ? "merged" : "closed"));
        }
        return Optional.empty();
    }

    private Effect proposeRepoAssignment(PullOperation operation) {
        OpenRepo open = state.open();
        Dashboard.Bulk bulk = open.work().bulk();
        if (bulk.running().isPresent()) {
            return refuseRepoBulk(WAIT);
        }
        List<WorkItem> marked = repoMarks();
        if (!marked.isEmpty()) {
            return proposeRepoOn(operation, marked);
        }
        Optional<WorkItem> item = open.work().pane().flatMap(Pane::selected);
        if (item.isEmpty()) {
            return refuseRepoBulk("Nothing selected");
        }
        return proposeRepoOn(operation, List.of(item.get()));
    }

    /**
     * P on the issues tab: pins the marked issues, or the one under the cursor when nothing is marked, and unpins them
     * when every one is pinned already.
     */
    private Effect proposeRepoPin() {
        OpenRepo open = state.open();
        if (open.work().bulk().running().isPresent()) {
            return refuseRepoBulk(WAIT);
        }
        List<WorkItem> items = repoMarks();
        if (items.isEmpty()) {
            Optional<WorkItem> item = open.work().pane().flatMap(Pane::selected);
            if (item.isEmpty()) {
                return refuseRepoBulk("Nothing selected");
            }
            items = List.of(item.get());
        }
        return proposeRepoOn(
                items.stream().allMatch(WorkItem::pinned) ? PullOperation.UNPIN : PullOperation.PIN, items);
    }

    private Effect proposeRepoOn(PullOperation operation, List<WorkItem> items) {
        OpenRepo open = state.open();
        RepoWork work = open.work();
        setOpen(open.withWork(work.withBulk(work.bulk().proposing(operation, items))));
        return Effect.NONE;
    }

    private Effect refuseRepoBulk(String reason) {
        OpenRepo open = state.open();
        RepoWork work = open.work();
        setOpen(open.withWork(work.withBulk(work.bulk().withNote(Optional.of(Note.refused(reason))))));
        return Effect.NONE;
    }

    private Effect confirmRepoBulk() {
        OpenRepo open = state.open();
        RepoWork work = open.work();
        Dashboard.Bulk bulk = work.bulk();
        Dashboard.Bulk.Proposal proposal = bulk.proposed().orElseThrow();
        long id = nextId();
        setOpen(open.withWork(work.withBulk(bulk.started(id, proposal))));
        return new Effect.RunBulk(id, proposal.operation(), proposal.items(), proposal.names());
    }

    private Effect confirmBulk() {
        Dashboard.Bulk bulk = listBulk();
        Dashboard.Bulk.Proposal proposal = bulk.proposed().orElseThrow();
        long id = nextId();
        setListBulk(bulk.started(id, proposal));
        return new Effect.RunBulk(id, proposal.operation(), proposal.items(), proposal.names());
    }

    /**
     * Applies the outcome of a bulk change. The items it changed are unmarked and the failed ones stay marked; the note
     * says what changed and what did not. After a merge or a close the searches are read again so the lists show GitHub's
     * state. An assignment moves the items here instead: GitHub's search takes a while to see it, and reading it at once
     * would put them back.
     */
    public Effect onBulkDone(BulkResult result) {
        return onBulkDone(result, BulkLabels.Change.NONE);
    }

    /**
     * {@code names} is what a label or assignee change gave and took off: the lists show it at once, since GitHub's search takes a
     * while to see it.
     */
    public Effect onBulkDone(BulkResult result, BulkLabels.Change names) {
        countAuthorsAgain();
        // Matched by id, not by the screen: the user may have left the screen the change was started from
        if (runs(state.dashboard().bulk(), result)) {
            bulkInSearch(result, names);
            Effect effect = onHomeBulkDone(result, names);
            setDashboard(state.dashboard().withBulk(state.dashboard().bulk().finished(result)));
            return withOpenItem(effect, result);
        }
        if (runs(state.search().bulk(), result)) {
            bulkInSearch(result, names);
            Effect effect = onHomeBulkDone(result, names);
            state = state.withSearch(
                    state.search().withBulk(state.search().bulk().finished(result)));
            return withOpenItem(effect, result);
        }
        if (state.open() != null && runs(state.open().work().bulk(), result)) {
            bulkInSearch(result, names);
            return withOpenItem(onRepoBulkDone(result, names), result);
        }
        return Effect.NONE;
    }

    /** What a bulk change made of the search results; the assignments go through {@link #showAssignment}. */
    private void bulkInSearch(BulkResult result, BulkLabels.Change names) {
        Predicate<WorkItem> changed = item -> result.succeeded(item.repo(), item.number());
        PullOperation operation = result.operation();
        if (operation == PullOperation.RELABEL) {
            showInSearch(relabelled(result, names));
        } else if (operation == PullOperation.REASSIGN) {
            showInSearch(reassigned(result, names));
        } else if (isDraftChange(operation)) {
            showInSearch(redrafted(result));
        } else if (operation == PullOperation.REOPEN) {
            showInSearch(changed, item -> item.withState(WorkItem.State.OPEN));
        } else if (leavesTheLists(operation)) {
            showInSearch(changed, item -> item.withState(closedBy(operation)));
        }
    }

    /** An item opened while the change ran on it was maybe read before its turn came: it is read again. */
    private Effect withOpenItem(Effect effect, BulkResult result) {
        if (state.open() == null) {
            return effect;
        }
        RepoRef repo = state.open().repo();
        Optional<Integer> number = state.open().work().detail().map(DetailScreen::number);
        if (number.filter(open -> result.succeeded(repo, open)).isEmpty()) {
            return effect;
        }
        Effect read = state.open().work().pull().isPresent()
                ? loadPull(PullScreen.Part.all())
                : loadIssue(IssueScreen.Part.all());
        return Effect.all(effect, read);
    }

    /** Gives each item the label change succeeded on the labels it now has on GitHub. */
    private static UnaryOperator<WorkItem> relabelled(BulkResult result, BulkLabels.Change names) {
        return item -> {
            if (!result.succeeded(item.repo(), item.number())) {
                return item;
            }
            return item.withShown(item.title(), item.draft(), names.applied(Picking.LABELS, item), item.labelColors());
        };
    }

    /** Gives each item the assignee change succeeded on the logins it now has on GitHub. */
    private static UnaryOperator<WorkItem> reassigned(BulkResult result, BulkLabels.Change names) {
        return item -> {
            if (!result.succeeded(item.repo(), item.number())) {
                return item;
            }
            return item.withAssignees(names.applied(Picking.ASSIGNEES, item));
        };
    }

    /** Gives the user's login to each item {@code changed} holds, or takes it away. */
    private static UnaryOperator<WorkItem> selfAssigned(Predicate<WorkItem> changed, String login, boolean assign) {
        return item -> {
            if (!changed.test(item) || item.assigned(login) == assign) {
                return item;
            }
            List<String> logins = new ArrayList<>(item.assignees());
            if (assign) {
                logins.add(login);
            } else {
                logins.removeIf(login::equalsIgnoreCase);
            }
            return item.withAssignees(logins);
        };
    }

    /**
     * After i or u succeeded: the rows of the dashboard and of the open repository say who is assigned now, since the
     * assignee picker starts from them and the search behind the dashboard takes a while to see the change.
     */
    private void showAssignment(Predicate<WorkItem> changed, PullOperation operation) {
        Optional<String> login = state.picker().login();
        if (!isAssignment(operation) || login.isEmpty()) {
            return;
        }
        UnaryOperator<WorkItem> change = selfAssigned(changed, login.get(), operation == PullOperation.ASSIGN);
        setDashboard(state.dashboard().withRelabelled(change));
        showInSearch(change);
        if (state.open() != null) {
            RepoWork work = state.open().work();
            setOpen(state.open()
                    .withWork(work.withPanes(
                                    work.pulls()
                                            .mapped(
                                                    change,
                                                    work.pulls().filter().asOf()),
                                    work.issues()
                                            .mapped(
                                                    change,
                                                    work.issues().filter().asOf()))
                            .withBulk(work.bulk().relabelled(change))));
        }
    }

    /** Gives each pull request the change succeeded on its new draft state, as the lists cannot wait for the search. */
    private static UnaryOperator<WorkItem> redrafted(BulkResult result) {
        boolean draft = result.operation() == PullOperation.CONVERT_TO_DRAFT;
        return item -> {
            if (!result.succeeded(item.repo(), item.number())) {
                return item;
            }
            return item.withShown(item.title(), draft, item.labels(), item.labelColors());
        };
    }

    private static boolean isDraftChange(PullOperation operation) {
        return operation == PullOperation.MARK_READY || operation == PullOperation.CONVERT_TO_DRAFT;
    }

    private static boolean runs(Dashboard.Bulk bulk, BulkResult result) {
        return bulk.running()
                .filter(running -> running.requestId() == result.requestId())
                .isPresent();
    }

    private Effect onRepoBulkDone(BulkResult result, BulkLabels.Change names) {
        showAssignment(item -> result.succeeded(item.repo(), item.number()), result.operation());
        // The dashboard lists the same items: it follows as it does after a change on the dashboard
        setDashboard(changedOnDashboard(
                state.dashboard(), result, names, state.picker().login()));
        OpenRepo open = state.open();
        RepoWork work = open.work();
        Dashboard.Bulk finished = work.bulk().finished(result);
        if (result.operation() == PullOperation.RELABEL) {
            UnaryOperator<WorkItem> change = relabelled(result, names);
            setOpen(open.withWork(work.withPanes(
                            work.pulls().mapped(change, now()), work.issues().mapped(change, now()))
                    .withBulk(finished)));
            return loadWork();
        }
        if (isAssignment(result.operation())) {
            setOpen(open.withWork(work.withBulk(finished)));
            return Effect.NONE;
        }
        if (result.operation() == PullOperation.REASSIGN) {
            UnaryOperator<WorkItem> change = reassigned(result, names);
            setOpen(open.withWork(work.withPanes(
                            work.pulls().mapped(change, now()), work.issues().mapped(change, now()))
                    .withBulk(finished)));
            return loadWork();
        }
        if (isDraftChange(result.operation())) {
            UnaryOperator<WorkItem> change = redrafted(result);
            setOpen(open.withWork(work.withPanes(work.pulls().mapped(change, now()), work.issues())
                    .withBulk(finished)));
            return loadWork();
        }
        if (result.operation() != PullOperation.APPROVE
                && result.operation() != PullOperation.WITHDRAW_REVIEW
                && result.operation() != PullOperation.REOPEN
                && !result.operation().pins()) {
            Predicate<WorkItem> kept = item -> !result.succeeded(item.repo(), item.number());
            setOpen(open.withWork(
                    shutIn(work, kept, closedBy(result.operation())).withBulk(finished)));
        } else {
            setOpen(open.withWork(work.withBulk(finished)));
        }
        return loadWork();
    }

    /**
     * A closed or merged item leaves the open lists, and what GitHub's search found, now; a list that shows closed items
     * keeps it in its place with its new state, rather than dropping it until the reload brings it back.
     */
    private RepoWork shutIn(RepoWork work, Predicate<WorkItem> kept, WorkItem.State closed) {
        UnaryOperator<WorkItem> shut = item -> kept.test(item) ? item : item.withState(closed);
        return work.withPanes(
                work.closedPulls()
                        ? work.pulls().mapped(shut, now())
                        : work.pulls().filtered(kept, now()),
                work.closedIssues()
                        ? work.issues().mapped(shut, now())
                        : work.issues().filtered(kept, now()));
    }

    /** The lists after the item on screen was closed or merged from it. */
    private void shutInLists(int number, PullOperation operation) {
        OpenRepo open = state.open();
        Predicate<WorkItem> shut =
                item -> item.number() == number && item.repo().equals(open.repo());
        setOpen(open.withWork(shutIn(open.work(), shut.negate(), closedBy(operation))));
        showInSearch(shut, item -> item.withState(closedBy(operation)));
    }

    /** A change run from the dashboard or the search: the dashboard and the repository kept open follow it. */
    private Effect onHomeBulkDone(BulkResult result, BulkLabels.Change names) {
        showAssignment(item -> result.succeeded(item.repo(), item.number()), result.operation());
        setDashboard(changedOnDashboard(
                state.dashboard(), result, names, state.picker().login()));
        // The repository left for the dashboard keeps its lists: they show the change once it is back on screen
        OpenRepo open = state.open();
        if (open == null
                || result.outcomes().stream()
                        .noneMatch(outcome -> outcome.ok() && outcome.repo().equals(open.repo()))) {
            return Effect.NONE;
        }
        if (leavesTheLists(result.operation())) {
            setOpen(open.withWork(shutIn(
                    open.work(), item -> !result.succeeded(item.repo(), item.number()), closedBy(result.operation()))));
        }
        return loadWork();
    }

    /** The state a change that closes an item leaves it in. */
    private static WorkItem.State closedBy(PullOperation operation) {
        return operation == PullOperation.MERGE || operation == PullOperation.ADMIN_MERGE
                ? WorkItem.State.MERGED
                : WorkItem.State.CLOSED;
    }

    /**
     * The dashboard once a change succeeded on some of its items. GitHub's search takes a while to see a change, and a
     * search read now would bring the old rows back, so the tiles change here instead.
     */
    private Dashboard changedOnDashboard(
            Dashboard dashboard, BulkResult result, BulkLabels.Change names, Optional<String> login) {
        if (result.operation() == PullOperation.RELABEL) {
            return dashboard.withRelabelled(relabelled(result, names));
        }
        if (result.operation() == PullOperation.REASSIGN) {
            Dashboard changed = dashboard;
            // The user's own place in the assigned tile follows the logins chosen, as i and u move it
            boolean mine = login.filter(me -> names.add().stream().anyMatch(me::equalsIgnoreCase))
                    .isPresent();
            boolean gone = login.filter(me -> names.remove().stream().anyMatch(me::equalsIgnoreCase))
                    .isPresent();
            if (!mine && !gone) {
                return changed.withRelabelled(reassigned(result, names));
            }
            for (BulkResult.Outcome outcome : result.outcomes()) {
                if (outcome.ok()) {
                    changed = changedOnDashboard(
                            changed,
                            outcome.repo(),
                            outcome.number(),
                            mine ? PullOperation.ASSIGN : PullOperation.UNASSIGN);
                }
            }
            // Include rows that just joined from the repository.
            return changed.withRelabelled(reassigned(result, names));
        }
        if (isDraftChange(result.operation())) {
            return dashboard.withRelabelled(redrafted(result));
        }
        Dashboard changed = dashboard;
        for (BulkResult.Outcome outcome : result.outcomes()) {
            // A withdrawn change request asks for no review: the pull request stays among those the user reviewed
            boolean moves = result.operation() != PullOperation.WITHDRAW_REVIEW || outcome.reviewRequested();
            if (outcome.ok() && moves) {
                changed = changedOnDashboard(changed, outcome.repo(), outcome.number(), result.operation());
            }
        }
        return changed;
    }

    /**
     * One item after a change: an assigned item moves to the assigned tile, an approved pull request to the reviewed
     * tile and back on a withdrawn approval, and a merged or closed one leaves the dashboard. A withdrawn change request
     * asks for no review and moves nothing: callers leave it out.
     */
    private Dashboard changedOnDashboard(Dashboard dashboard, RepoRef repo, int number, PullOperation operation) {
        Predicate<WorkItem> same =
                item -> item.number() == number && item.repo().equals(repo);
        if (leavesTheLists(operation)) {
            return dashboard.withoutItems(same);
        }
        // An item no tile shows yet joins with its row of the repository's lists, or of the search
        Optional<WorkItem> item = Stream.concat(
                        Arrays.stream(Dashboard.Group.values()).flatMap(group -> dashboard.allRows(group).stream()),
                        listedRows().filter(row -> row.state() == WorkItem.State.OPEN))
                .filter(same)
                .findFirst();
        if (item.isEmpty()) {
            return dashboard;
        }
        return switch (operation) {
            case ASSIGN, UNASSIGN -> dashboard.withAssigned(item.get(), operation == PullOperation.ASSIGN);
            case APPROVE, WITHDRAW_REVIEW -> dashboard.withReviewed(item.get(), operation == PullOperation.APPROVE);
            default -> dashboard;
        };
    }

    /** The pull requests and issues the open repository lists, then those the search found. */
    private Stream<WorkItem> listedRows() {
        Stream<WorkItem> found = state.search().rows().stream();
        return state.open() == null
                ? found
                : Stream.of(
                                state.open().work().pulls().allRows().stream(),
                                state.open().work().issues().allRows().stream(),
                                found)
                        .flatMap(rows -> rows);
    }

    private static boolean isAssignment(PullOperation operation) {
        return operation == PullOperation.ASSIGN || operation == PullOperation.UNASSIGN;
    }

    /**
     * The key r reads the screen again. While a read of the screen is still running, r does nothing: the status bar
     * already says it is refreshing, and a second read would only repeat the first.
     */
    private Effect refresh() {
        authorCounts.expire(now());
        return switch (state.screen()) {
            // The repository list starts over: a long listing of every repository can be cut short this way
            case PICKER -> load();
            case PROFILE -> throw new IllegalStateException();
            case AGENTS -> agents.checkAgents();
            case DASHBOARD -> state.dashboard().progress().busy() ? Effect.NONE : loadDashboard(true);
            case INBOX -> state.inbox().loading() ? Effect.NONE : loadInbox();
            case SEARCH -> {
                if (state.search().code().shown()) {
                    yield readCode(false);
                }
                yield state.search().loading() ? Effect.NONE : readSearch(false);
            }
            case FEED -> state.feed().loading() ? Effect.NONE : loadFeed();
            case REPOSITORY -> {
                if (isBusy(state.open())) {
                    yield Effect.NONE;
                }
                // On a pull request, r reads the pull request alone: the repository behind it did not change here
                if (pullOpen()) {
                    yield state.open().work().pull().orElseThrow().busy()
                            ? Effect.NONE
                            : loadPull(PullScreen.Part.all());
                }
                if (issueOpen()) {
                    yield state.open().work().issue().orElseThrow().busy()
                            ? Effect.NONE
                            : loadIssue(IssueScreen.Part.all());
                }
                yield state.open().progress().busy() ? Effect.NONE : reloadRepo();
            }
        };
    }

    /**
     * Reads the repository again: the clone, GitHub's facts, and both lists. Every part carries the same request id, so
     * one refresh replaces all of them together.
     */
    private Effect reloadRepo() {
        return reloadRepo(false);
    }

    /** {@code pushed}: GitHub is given time to start the runs of the push before they are read. */
    private Effect reloadRepo(boolean pushed) {
        OpenRepo open = state.open();
        long id = nextId();
        // The watch state may have changed on GitHub: the overview says it is asked rather than show the old one
        if (open.info().orElse(null) instanceof RepoInfo.Details details) {
            open = open.withInfo(details.withWatching(RepoInfo.Watching.ASKING).withStarsAsking());
        }
        setOpen(rereadingLists(
                open.withRequest(id).withProgress(open.progress().started(EnumSet.allOf(OpenRepo.Part.class)))));
        List<Effect> effects = new ArrayList<>(List.of(
                new Effect.LoadRepo(id, open.repo(), open.path(), state.picker().root()),
                new Effect.LoadWork(
                        id,
                        open.repo(),
                        open.work().closedPulls(),
                        open.work().closedIssues(),
                        false,
                        pagesRead(open.work().pulls()),
                        pagesRead(open.work().issues()))));
        if (open.work().pull().isPresent()) {
            effects.add(loadPull(PullScreen.Part.all(), id));
        }
        if (open.work().issue().isPresent()) {
            effects.add(loadIssue(IssueScreen.Part.all(), id));
        }
        if (open.work().actions().asked()) {
            effects.add(pushed ? loadRunsLater() : loadRuns());
        }
        if (open.work().releases().asked()) {
            effects.add(loadReleases());
        }
        if (discussions.rereads()) {
            effects.add(discussions.load());
        }
        if (open.work().discussion().isPresent()) {
            effects.add(discussions.rereadDiscussion());
        }
        if (open.path().isEmpty()) {
            effects.add(loadRemoteFiles(open.work().remote().branch()));
        }
        if (onOverview()) {
            effects.add(loadYearCommits());
            effects.add(loadCommitters());
        } else {
            setCommits(state.open().work().commits().stale());
            setCommitters(state.open().work().committers().stale());
        }
        effects.addAll(searchesAgain(true, true, true));
        // The lists mark what an agent works on, also in a tab opened before this start
        effects.add(agents.checkAgents());
        return new Effect.Batch(effects);
    }

    /**
     * The clone read again after git changed it: a commit, an edit, a stash or a worktree changes nothing on GitHub, so
     * neither its facts nor its lists are asked again. A read still running may have started before the change: all of it
     * is replaced then.
     */
    private Effect reloadClone() {
        OpenRepo open = state.open();
        if (open.path().isEmpty() || open.progress().busy()) {
            return reloadRepo();
        }
        setOpen(open.withProgress(open.progress().adding(EnumSet.of(OpenRepo.Part.DETAILS))));
        return new Effect.LoadClone(open.requestId(), open.path().get());
    }

    /**
     * The files of a branch on GitHub, for the overview of a repository that is not cloned. A new read of the branch on
     * screen keeps the tree, its open folders and the cursor until the answer comes; another branch starts afresh.
     */
    private Effect loadRemoteFiles(Optional<String> branch) {
        long id = nextId();
        RepoWork work = state.open().work();
        RepoWork next =
                branch.equals(work.remote().branch()) && work.remote().requestId() != RemoteFiles.NONE.requestId()
                        ? work.withRemote(work.remote().rereading(id))
                        : work.withRemote(RemoteFiles.reading(id, branch))
                                .withFiles(FileTree.EMPTY)
                                .withReadme(ReadmeTile.UNREAD);
        setOpen(state.open().withWork(next));
        return new Effect.LoadRemoteFiles(
                id,
                state.open().repo(),
                branch,
                next.remote().known(),
                next.files().isEmpty());
    }

    /** The branch whose files the overview of a repository that is not cloned shows, once GitHub named it. */
    private Optional<String> shownBranch() {
        return state.open().work().remote().branch().or(() -> RepoPlan.defaultBranch(state.open()));
    }

    /** Reads only the given parts of the open pull request: the rest stays on screen as it is. */
    private Effect loadPull(Set<PullScreen.Part> parts) {
        return state.open().work().pull().isPresent() ? loadPull(parts, nextId()) : Effect.NONE;
    }

    private Effect loadPull(Set<PullScreen.Part> parts, long id) {
        return loadPull(parts, id, Duration.ZERO);
    }

    private Effect loadPull(Set<PullScreen.Part> asked, long id, Duration delay) {
        Set<PullScreen.Part> parts = withEvents(asked, PullScreen.Part.HEAD, PullScreen.Part.EVENTS);
        updatePull(pull -> pull.requesting(parts, id));
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (parts.contains(PullScreen.Part.HEAD)) {
            headReads.put(
                    id,
                    new HeadRead(
                            state.open().repo(),
                            pull.head()
                                    .map(head -> new HeadRead.Shown(
                                            head.state(), head.assignees(), head.reviewRequests()))));
        }
        return new Effect.LoadPull(
                id,
                state.open().repo(),
                pull.number(),
                parts,
                pull.head().map(PullRequest::headSha),
                pull.head().map(PullRequest::base),
                delay);
    }

    /**
     * The parts asked, with the timeline when the head is among them: whatever changed the head (a label, an assignee,
     * a close, a rename, a push) is also an event between the comments.
     */
    private static <P extends Enum<P>> Set<P> withEvents(Set<P> asked, P head, P events) {
        if (!asked.contains(head) || asked.contains(events)) {
            return asked;
        }
        Set<P> parts = EnumSet.copyOf(asked);
        parts.add(events);
        return parts;
    }

    /** Reads the checks again once GitHub has had time to start the runs just approved or asked for. */
    private Effect loadChecksLater() {
        return loadPullLater(EnumSet.of(PullScreen.Part.CHECKS));
    }

    /** Reads parts of the open pull request that GitHub only changes a moment after it answers. */
    private Effect loadPullLater(Set<PullScreen.Part> parts) {
        return state.open().work().pull().isPresent() ? loadPull(parts, nextId(), DISPATCH_DELAY) : Effect.NONE;
    }

    /** The pull requests and issues of the repository, read again after a merge or a close changed them. */
    private Effect loadWork() {
        RepoWork work = state.open().work();
        return loadWork(pagesRead(work.pulls()), pagesRead(work.issues()));
    }

    private Effect loadWork(int pullPages, int issuePages) {
        return loadWork(pullPages, issuePages, true);
    }

    /** The pull requests alone, after a change of one that no issue shows; see {@link #loadIssueList}. */
    private Effect loadPullList() {
        RepoWork work = state.open().work();
        return settled(work.issues()) ? loadWork(pagesRead(work.pulls()), 0) : loadWork();
    }

    /**
     * The issues alone, after a change of one that no pull request shows. Both lists when the pull requests are still on
     * their way: a new read of the lists drops the answers of the one before it.
     */
    private Effect loadIssueList() {
        RepoWork work = state.open().work();
        return settled(work.pulls()) ? loadWork(0, pagesRead(work.issues())) : loadWork();
    }

    /**
     * Whether a list was read and no answer that adds to it is on its way: its reviews, checks and pins come after its
     * last page.
     */
    private boolean settled(Pane pane) {
        return !state.open().progress().pending().contains(OpenRepo.Part.LISTS)
                && pane.items() instanceof Items.Ready ready
                && !ready.reading()
                && pane.growing().isEmpty();
    }

    /** {@code fresh} after a change: the copy saved before it is not shown. */
    private Effect loadWork(int pullPages, int issuePages, boolean fresh) {
        long id = nextId();
        RepoWork work = state.open().work();
        setOpen(state.open()
                .withListsRequest(id)
                .withWork(work.withPanes(
                        pullPages > 0 ? work.pulls().rereading() : work.pulls(),
                        issuePages > 0 ? work.issues().rereading() : work.issues())));
        return new Effect.LoadWork(
                id,
                state.open().repo(),
                state.open().work().closedPulls(),
                state.open().work().closedIssues(),
                fresh,
                pullPages,
                issuePages);
    }

    /**
     * Both lists marked as read again until their first answer: more pages are not added to a list a new read is about
     * to replace, nor to the list shown before c changed which one is asked for.
     */
    private static OpenRepo rereadingLists(OpenRepo open) {
        RepoWork work = open.work();
        return open.withWork(
                work.withPanes(work.pulls().rereading(), work.issues().rereading()));
    }

    /** How many pages of a list to read again: the ones it holds, or the first ones when it holds fewer. */
    private static int pagesRead(Pane pane) {
        return pane.items() instanceof Items.Ready ready
                ? Math.max(WorkClient.FIRST_PAGES, ready.pages())
                : WorkClient.FIRST_PAGES;
    }

    /**
     * The next pages of the list on screen, when its cursor nears the end of what it holds and GitHub has more. Not while
     * that list is still arriving ({@link Items.Ready#reading}): the pages it holds are not settled yet. The other list
     * may still be read; a refresh that replaces this one drops the pages, as {@link #onMoreWork} says.
     */
    private Effect growList() {
        OpenRepo open = state.open();
        RepoWork work = open.work();
        if (work.detailOpen() || !work.onItemList()) {
            return Effect.NONE;
        }
        boolean pullRequests = work.section() == Section.PULLS;
        Optional<Effect> found = growFound(pullRequests);
        if (found.isPresent()) {
            return found.get();
        }
        Pane pane = pullRequests ? work.pulls() : work.issues();
        if (!pane.wantsMore() || !(pane.items() instanceof Items.Ready ready)) {
            return Effect.NONE;
        }
        long id = nextId();
        Pane growing = pane.growing(id);
        setOpen(open.withWork(
                pullRequests ? work.withPanes(growing, work.issues()) : work.withPanes(work.pulls(), growing)));
        return new Effect.LoadMoreWork(
                id,
                open.listsId(),
                open.repo(),
                pullRequests,
                pullRequests ? work.closedPulls() : work.closedIssues(),
                ready.pages());
    }

    /**
     * Whether the arrows go to the file tree: the overview of a clone, or of a repository that is not cloned with the
     * files of a branch on GitHub, with nothing proposed or open over it.
     */
    private boolean onFiles() {
        return state.screen() == Screen.REPOSITORY
                && state.upstream().isEmpty()
                && !state.open().work().detailOpen()
                && state.open().work().section() == Section.OVERVIEW
                && state.open().proposed().isEmpty();
    }

    private void setFiles(FileTree files) {
        setOpen(state.open().withWork(state.open().work().withFiles(files)));
    }

    private Effect confirm() {
        OpenRepo open = state.open();
        return open.proposed().map(this::start).orElse(Effect.NONE);
    }

    /**
     * The key u proposes whichever update the plan offers: a pull of the branch checked out, or on a detached HEAD a
     * switch to the default branch and a pull.
     */
    private Effect proposeUpdate() {
        if (state.screen() != Screen.REPOSITORY || state.open().work().section() != Section.OVERVIEW) {
            return Effect.NONE;
        }
        OpenRepo open = state.open();
        if (untracking(open)
                && (RepoPlan.onDefaultBranch(open)
                        || open.git().filter(GitStatus::detached).isPresent())) {
            return propose(RepoOperation.TRACK_DEFAULT);
        }
        RepoPlan plan = RepoPlan.of(open);
        if (plan.update().isPresent()) {
            return propose(plan.update().get().operation());
        }
        String reason = plan.cloneOffer().isPresent()
                ? "Not cloned yet: press c to clone it"
                : plan.blocked().orElse("Nothing to update");
        Note note = plan.settled() && plan.cloneOffer().isEmpty() ? Note.info(reason) : Note.refused(reason);
        setOpen(open.withProposed(Optional.empty()).withNote(Optional.of(note)));
        return Effect.NONE;
    }

    /**
     * The key U: on a branch other than the default one, the choice between switching to the default branch to update it
     * and updating it while staying. On the default branch itself, it is the update u proposes.
     */
    private Effect proposeUpdateDefault() {
        if (state.screen() != Screen.REPOSITORY || state.open().work().section() != Section.OVERVIEW) {
            return Effect.NONE;
        }
        OpenRepo open = state.open();
        if (untracking(open)) {
            return propose(RepoOperation.TRACK_DEFAULT);
        }
        Optional<String> defaultBranch = RepoPlan.defaultBranch(open);
        if (defaultBranch.isPresent()
                && open.git()
                        .filter(git -> !git.detached())
                        .map(GitStatus::branch)
                        .filter(defaultBranch.get()::equals)
                        .isPresent()) {
            return proposeUpdate();
        }
        if (open.running().isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        List<RepoPlan.Offer> choices = RepoPlan.defaultBranchChoices(open);
        if (choices.isEmpty()) {
            return propose(RepoOperation.UPDATE_DEFAULT);
        }
        setOpen(open.withNote(Optional.empty()));
        return setRepoPopup(new RepoPopup.DefaultBranch(choices, 0));
    }

    /** The key t: runs a workflow on the actions tab, or proposes a draft toggle on a pull request or a list. */
    private Effect draft() {
        return onActions()
                ? openDispatch()
                : popupAllowed() && pullOpen()
                        ? proposePull(PullPlan.draftToggle(
                                state.open().work().pull().orElseThrow().detail()))
                        : !state.helpVisible() && (state.screen() == Screen.DASHBOARD || repoPullList())
                                ? proposeListDraft()
                                : Effect.NONE;
    }

    /** The key s: proposes a fork sync. Only on the overview, where the clone and the fork are shown. */
    private Effect repositoryCommand(RepoOperation operation) {
        if (state.screen() != Screen.REPOSITORY || state.open().work().section() != Section.OVERVIEW) {
            return Effect.NONE;
        }
        return propose(operation);
    }

    /** Waits for Enter. An operation the plan does not offer is refused, with the reason. */
    private Effect propose(RepoOperation operation) {
        OpenRepo open = state.open();
        if (open.running().isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        // Another proposal drops a picked branch waiting behind the confirm line, so Esc does not bring it back
        if (operation != RepoOperation.SWITCH_BRANCH
                && operation != RepoOperation.CREATE_BRANCH
                && chosenBranch(open).isPresent()) {
            open = open.withWork(open.work().withPopup(Optional.empty()));
        }
        Optional<String> refusal = refusal(open, operation);
        if (refusal.isPresent()) {
            boolean settled = operation == RepoOperation.RESET && RepoPlan.alreadyReset(open)
                    || operation == RepoOperation.PULL && RepoPlan.alreadyPulled(open);
            Note note = settled ? Note.info(refusal.get()) : Note.refused(refusal.get());
            setOpen(open.withProposed(Optional.empty()).withNote(Optional.of(note)));
        } else {
            setOpen(open.withProposed(Optional.of(operation)).withNote(Optional.empty()));
        }
        return Effect.NONE;
    }

    private boolean untracking(OpenRepo open) {
        return RepoPlan.trackDefault(open, state.picker().login()).isPresent();
    }

    /**
     * Asks once per clone, and again after a change of its remotes, to give the default branch a remote to pull from.
     * Waits until nothing else takes the keys on the overview.
     */
    private void offerTracking() {
        if (profiles.page != null
                || state.screen() != Screen.REPOSITORY
                || !onOverview()
                || state.helpVisible()
                || state.quitAsked()
                || state.filtering()
                || state.doctor().isPresent()
                || agents.state().popup().isPresent()
                || remotesChanged) {
            return;
        }
        OpenRepo open = state.open();
        if (open.path().isEmpty()
                || trackingAsked.contains(open.path().get())
                || open.running().isPresent()
                || open.proposed().isPresent()
                || open.work().popup().isPresent()
                || !RepoPlan.pullRemoteKnown(open, state.picker().login())
                || !untracking(open)) {
            return;
        }
        trackingAsked.add(open.path().get());
        setOpen(open.withProposed(Optional.of(RepoOperation.TRACK_DEFAULT)));
    }

    void onUpstreamClone(long id, RepoRef parent) {
        if (!isCurrentAction(id) || state.open().running().orElse(null) != RepoOperation.CLONE) {
            return;
        }
        OpenRepo open = state.open().withRunning(Optional.empty());
        setOpen(open);
        if (onOverview()
                && open.work().popup().isEmpty()
                && open.path().isEmpty()
                && RepoPlan.forkParent(open).filter(parent::equals).isPresent()) {
            propose(RepoOperation.ADD_FORK_REMOTE);
        }
    }

    /** Checks the proposal again before it runs: the clone may have changed since it was shown. */
    private Effect start(RepoOperation operation) {
        OpenRepo open = state.open();
        Optional<String> refusal = refusal(open, operation);
        if (refusal.isPresent()) {
            setOpen(open.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        long id = nextId();
        Optional<String> branch = chosenBranch(open);
        List<BranchDeletion> deletions =
                chosenDeletion(open).map(RepoPopup.Branches.Choice::deletions).orElse(List.of());
        List<Kept> kept = operation == RepoOperation.DELETE_BRANCH
                ? branchPicker()
                        .flatMap(RepoPopup.Branches::deletion)
                        .map(RepoPopup.Branches.Deletion::kept)
                        .orElse(List.of())
                : List.of();
        // The picker closes while the branches go, and comes back after: what GitHub said of them waits meanwhile
        deletedFrom = operation == RepoOperation.DELETE_BRANCH ? branchPicker() : Optional.empty();
        setOpen(open.withAction(id)
                .withProposed(Optional.empty())
                .withRunning(Optional.of(operation))
                .withNote(Optional.empty())
                .withWork(open.work().withPopup(Optional.empty())));
        String defaultBranch = open.info()
                .filter(RepoInfo.Details.class::isInstance)
                .map(info -> ((RepoInfo.Details) info).defaultBranch())
                .orElse("");
        Optional<String> remote = switch (operation) {
            case PUSH -> RepoPlan.chosenRemote(open);
            case TRACK_DEFAULT, SWITCH_AND_UPDATE, SWITCH_BRANCH ->
                RepoPlan.pullRemote(open, state.picker().login());
            default -> Optional.empty();
        };
        return new Effect.Run(
                id,
                operation,
                open.repo(),
                open.path(),
                open.root(),
                defaultBranch,
                branch,
                deletions,
                kept,
                remote,
                operation == RepoOperation.RESET ? open.git() : Optional.empty(),
                RepoPlan.forkParent(open));
    }

    /** The branch picked in the picker, while its switch waits for Enter. */
    private static boolean creatingBranch(OpenRepo open) {
        return open.work().popup().orElse(null) instanceof RepoPopup.Branches branches
                && branches.create()
                && branches.chosen().isPresent();
    }

    private static Optional<String> chosenBranch(OpenRepo open) {
        return open.work()
                .popup()
                .filter(RepoPopup.Branches.class::isInstance)
                .flatMap(popup -> ((RepoPopup.Branches) popup).chosen());
    }

    /** The way to delete the branches under the cursor of the picker, once git has counted what it loses. */
    private static Optional<RepoPopup.Branches.Choice> chosenDeletion(OpenRepo open) {
        return open.work()
                .popup()
                .filter(RepoPopup.Branches.class::isInstance)
                .flatMap(popup -> ((RepoPopup.Branches) popup).deletion())
                .flatMap(RepoPopup.Branches.Deletion::selected);
    }

    private boolean onOverview() {
        return state.onOverview();
    }

    // The default branch choice, the push target, and the stash, remotes and worktrees popups

    /** Whether E lists the remotes: on the overview of a clone, with no popup open. */
    private boolean remotesKey() {
        return onOverview()
                && !state.helpVisible()
                && state.open().path().isPresent()
                && state.repoPopup().isEmpty()
                && state.open().proposed().isEmpty();
    }

    private Set<String> blockedRemotes() {
        return state.open().git().map(GitStatus::blocked).orElse(Set.of());
    }

    /** The U choice: Enter proposes the row, and the popup waits behind the confirmation. */
    private Effect defaultBranchCommand(RepoPopup.DefaultBranch choice, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(choice.moved(-1));
            case MOVE_DOWN -> setRepoPopup(choice.moved(1));
            case HOME -> setRepoPopup(choice.moved(-FAR));
            case END -> setRepoPopup(choice.moved(FAR));
            case OPEN -> propose(choice.chosen().operation());
            case CLOSE_OVERLAY -> setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    private boolean leaseAllowed(OpenRepo open, String remote) {
        return canRewrite(open)
                && open.running().isEmpty()
                && open.git()
                        .filter(g -> g.ahead() > 0
                                && g.behind() > 0
                                && !g.blocked().contains(remote)
                                && g.upstream()
                                        .filter((remote + "/" + g.branch())::equals)
                                        .isPresent())
                        .isPresent();
    }

    private Effect offerPush(OpenRepo open, String remote) {
        if (!leaseAllowed(open, remote)) return propose(RepoOperation.PUSH);
        long id = nextId();
        setRepoPopup(new RepoPopup.Rewrite(id, Optional.empty(), 0, false));
        return new Effect.CheckLease(
                id, open.path().orElseThrow(), open.git().orElseThrow().branch(), remote);
    }

    public void onLease(long id, Git.Lease lease) {
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Rewrite r && r.id() == id)
            setRepoPopup(new RepoPopup.Rewrite(id, Optional.of(lease), 0, false));
    }

    public Effect onRewriteDone(long id, Note note) {
        if (!(state.repoPopup().orElse(null) instanceof RepoPopup.Rewrite r) || r.id() != id) return Effect.NONE;
        setRepoPopup(Optional.empty());
        setOpen(state.open().withNote(Optional.of(note)));
        // GitHub has the new commits, as after a plain push: the lists, their checks and the runs are read again too
        return note.ok() ? reloadRepo(true) : Effect.NONE;
    }

    private Effect rewriteCommand(RepoPopup.Rewrite r, Command command) {
        if (command == Command.QUIT) return Effect.QUIT;
        if (r.pushing()) return Effect.NONE;
        if (command == Command.CLOSE_OVERLAY) return setRepoPopup(Optional.empty());
        if (r.lease().isEmpty()) return Effect.NONE;
        Git.Lease lease = r.lease().get();
        if (command == Command.OPEN && leaseAllowed(state.open(), lease.remote())) {
            long id = nextId();
            setRepoPopup(new RepoPopup.Rewrite(id, r.lease(), r.offset(), true));
            return new Effect.ForcePush(id, state.open().path().orElseThrow(), lease);
        }
        int delta = command == Command.MOVE_UP ? -1 : command == Command.MOVE_DOWN ? 1 : 0;
        return setRepoPopup(new RepoPopup.Rewrite(
                r.id(),
                r.lease(),
                Math.clamp(r.offset() + delta, 0, Math.max(0, lease.lost().size() - Math.max(1, height - 6))),
                false));
    }

    /**
     * P on the overview: with more than one remote, the push popup picks where the branch goes, the remote it pushes
     * to by default first. With one, the push is proposed at once.
     */
    private Effect proposePush() {
        if (!onOverview() || state.helpVisible()) {
            return Effect.NONE;
        }
        OpenRepo open = state.open();
        List<Remote> remotes = open.git().map(GitStatus::remotes).orElse(List.of());
        if (remotes.size() < 2 || open.running().isPresent()) {
            return open.git().isEmpty() ? propose(RepoOperation.PUSH) : offerPush(open, RepoPlan.pushRemote(open));
        }
        // Detached, a pull request's branch: no remote would take it, so the refusal comes first
        GitStatus git = open.git().orElseThrow();
        if (git.detached() || git.pull().isPresent()) {
            return propose(RepoOperation.PUSH);
        }
        setOpen(open.withNote(Optional.empty()));
        return setRepoPopup(RepoPopup.PushTarget.of(
                remotes, git.blocked(), RepoPlan.pushRemote(open), Optional.empty(), Optional.empty()));
    }

    /**
     * The push popup: Enter on a remote proposes the push there, and Enter in the confirmation runs it. A blocked remote
     * is refused with the way to unblock it. Esc goes back to the tags it came from, or closes.
     */
    private Effect pushTargetCommand(RepoPopup.PushTarget target, Command command) {
        if (target.tag().isPresent() && target.chosen().isPresent()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> startTargetTagPush(target);
                case CLOSE_OVERLAY -> setRepoPopup(target.choosing(Optional.empty()));
                default -> Effect.NONE;
            };
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(target.moved(-1));
            case MOVE_DOWN -> setRepoPopup(target.moved(1));
            case HOME -> setRepoPopup(target.moved(-FAR));
            case END -> setRepoPopup(target.moved(FAR));
            case CLOSE_OVERLAY ->
                target.back().isPresent() ? setRepoPopup(target.back()) : setRepoPopup(Optional.empty());
            case OPEN -> {
                Optional<Remote> remote = target.selected();
                if (remote.isEmpty()) {
                    yield Effect.NONE;
                }
                String name = remote.get().name();
                if (target.blocked().contains(name)) {
                    yield setRepoPopup(target.withNote(Note.refused(RepoPlan.blockedWords(name))));
                }
                if (target.tag().isPresent()) {
                    Tag tag = target.tag().get();
                    // Whether the remote has the tag was read for one remote only
                    Optional<String> refusal = target.back()
                            .filter(tags -> tags.remote().equals(name))
                            .flatMap(tags -> RepoPlan.tagPushRefusal(tag, name));
                    yield refusal.isPresent()
                            ? setRepoPopup(target.withNote(Note.info(refusal.get())))
                            : setRepoPopup(target.choosing(Optional.of(name)));
                }
                setRepoPopup(target.choosing(Optional.of(name)));
                Effect proposed = offerPush(state.open(), name);
                if (proposed instanceof Effect.CheckLease) yield proposed;
                // A refusal leaves the popup on screen, with the reason in it and no remote waiting
                if (state.open().proposed().isEmpty()) {
                    Optional<Note> refused = state.open().note();
                    setOpen(state.open().withNote(Optional.empty()));
                    setRepoPopup(refused.map(target::withNote).orElse(target));
                }
                yield proposed;
            }
            default -> Effect.NONE;
        };
    }

    /** Enter in the confirmation of a tag's push: the tags come back, waiting for git. */
    private Effect startTargetTagPush(RepoPopup.PushTarget target) {
        Optional<Path> checkout = state.open().path();
        if (checkout.isEmpty() || target.back().isEmpty()) {
            return setRepoPopup(target.choosing(Optional.empty()));
        }
        long id = nextId();
        setRepoPopup(target.back().get().started(id));
        return new Effect.PushTag(
                id,
                checkout.get(),
                target.chosen().orElseThrow(),
                target.tag().orElseThrow().name());
    }

    /** z on the overview of a clone: the stashes, read from git each time the popup opens. */
    private Effect openStashes() {
        OpenRepo open = state.open();
        Optional<String> refusal = RepoPlan.createBranchRefusal(open);
        if (refusal.isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        long id = nextId();
        int changes = open.git().map(git -> git.changed() + git.untracked()).orElse(0);
        setOpen(open.withNote(Optional.empty()));
        setRepoPopup(RepoPopup.Stashes.loading(id, changes));
        return new Effect.ReadClone(id, open.path().orElseThrow(), Effect.CloneList.STASHES);
    }

    /** E on the overview of a clone: its remotes, and the ones worth adding. */
    private Effect openRemotes() {
        OpenRepo open = state.open();
        Optional<String> refusal = RepoPlan.createBranchRefusal(open);
        if (refusal.isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        long id = nextId();
        setOpen(open.withNote(Optional.empty()));
        setRepoPopup(RepoPopup.Remotes.loading(
                id, RepoPlan.remoteSuggestions(open, state.picker().login()), RepoPlan.namedRemote(open)));
        return new Effect.ReadClone(id, open.path().orElseThrow(), Effect.CloneList.REMOTES);
    }

    /** Y on the overview of a clone: its worktrees. */
    private Effect openWorktrees() {
        OpenRepo open = state.open();
        Optional<String> refusal = RepoPlan.createBranchRefusal(open);
        if (refusal.isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        setOpen(open.withNote(Optional.empty()));
        return readWorktrees(Optional.empty());
    }

    /** Y on a pull request: the worktrees of the clone over it, the cursor on the one that has its branch. */
    private Effect openPullWorktrees() {
        OpenRepo open = state.open();
        PullScreen pull = open.work().pull().orElseThrow();
        Optional<String> refusal = detailBusy(open)
                ? Optional.of(WAIT)
                : pull.head().isEmpty()
                        ? Optional.of("Still loading the pull request")
                        : RepoPlan.pullWorktreesRefusal(open, pull.number());
        if (refusal.isPresent()) {
            updatePull(current -> current.withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        updatePull(current -> current.withProposed(Optional.empty()).withNote(Optional.empty()));
        return readWorktrees(Optional.of(new RepoPopup.Worktrees.OfPull(
                pull.number(), RepoPlan.localBranches(open, pull.head().get()))));
    }

    private Effect readWorktrees(Optional<RepoPopup.Worktrees.OfPull> pull) {
        long id = nextId();
        Path checkout = state.open().path().orElseThrow();
        setRepoPopup(RepoPopup.Worktrees.loading(id, checkout, worktreeFolders, pull));
        return new Effect.ReadClone(id, checkout, Effect.CloneList.WORKTREES);
    }

    /** Puts {@code list} back in whichever of the three popups is open. */
    private Effect setList(RepoPopup popup, RepoPopup.ListState<?> list) {
        return setRepoPopup(withList(popup, list));
    }

    @SuppressWarnings("unchecked")
    private static RepoPopup withList(RepoPopup popup, RepoPopup.ListState<?> list) {
        return switch (popup) {
            case RepoPopup.Stashes stashes -> stashes.with((RepoPopup.ListState<GitStash>) list);
            case RepoPopup.Remotes remotes -> remotes.with((RepoPopup.ListState<GitRemote>) list);
            case RepoPopup.Worktrees worktrees -> worktrees.with((RepoPopup.ListState<GitWorktree>) list);
            default -> popup;
        };
    }

    private Effect setLineInput(RepoPopup.LineInput input) {
        RepoPopup popup = state.repoPopup().orElseThrow();
        return setList(popup, AppState.listOf(popup).orElseThrow().withInput(Optional.of(input)));
    }

    /**
     * The keys every one of the three popups shares: while a change waits, Enter runs it and Esc takes it back; while
     * git runs it, only q answers; while a line is typed, Backspace erases and Esc stops typing. Empty when the popup
     * takes the key itself.
     */
    private Optional<Effect> listCommon(RepoPopup popup, RepoPopup.ListState<?> list, Command command) {
        if (command == Command.QUIT
                && (list.input().isEmpty() || list.proposed().isPresent())) {
            return Optional.of(Effect.QUIT);
        }
        if (list.running().isPresent()) {
            return Optional.of(Effect.NONE);
        }
        if (list.proposed().isPresent()) {
            return Optional.of(
                    switch (command) {
                        case OPEN -> startCloneChange(popup, list);
                        case CLOSE_OVERLAY -> setList(popup, list.proposing(Optional.empty()));
                        default -> Effect.NONE;
                    });
        }
        if (list.input().isPresent()) {
            RepoPopup.LineInput input = list.input().get();
            return switch (command) {
                case BACKSPACE ->
                    Optional.of(
                            setList(popup, list.withInput(Optional.of(input.withValue(erasedFrom(input.current()))))));
                case CLOSE_OVERLAY -> Optional.of(setList(popup, list.withInput(Optional.empty())));
                default -> Optional.empty();
            };
        }
        int rows = switch (popup) {
            case RepoPopup.Stashes stashes -> stashes.rows();
            case RepoPopup.Remotes remotes -> remotes.rows();
            default -> list.list().size();
        };
        int cursor = Clamp.index(list.cursor(), rows);
        int page = Math.max(1, AppView.readerRows(height) - 2);
        return switch (command) {
            case MOVE_UP -> Optional.of(setList(popup, list.movedTo(Math.max(0, cursor - 1))));
            case MOVE_DOWN -> Optional.of(setList(popup, list.movedTo(Math.min(rows - 1, cursor + 1))));
            case PAGE_UP -> Optional.of(setList(popup, list.movedTo(Math.max(0, cursor - page))));
            case PAGE_DOWN -> Optional.of(setList(popup, list.movedTo(Math.min(rows - 1, cursor + page))));
            case HOME -> Optional.of(setList(popup, list.movedTo(0)));
            case END -> Optional.of(setList(popup, list.movedTo(Math.max(0, rows - 1))));
            case CLOSE_OVERLAY -> Optional.of(setRepoPopup(Optional.empty()));
            default -> Optional.empty();
        };
    }

    private Effect propose(RepoPopup popup, RepoPopup.ListState<?> list, CloneChange change) {
        if (state.open().running().isPresent()) {
            return setList(popup, list.withNote(Note.refused(WAIT)));
        }
        return setList(popup, list.proposing(Optional.of(change)));
    }

    private Effect refuse(RepoPopup popup, RepoPopup.ListState<?> list, String reason) {
        return setList(popup, list.withNote(Note.refused(reason)));
    }

    /** Enter in the confirmation: the only place a stash, a remote or a worktree changes. */
    private Effect startCloneChange(RepoPopup popup, RepoPopup.ListState<?> list) {
        Optional<Path> checkout = state.open().path();
        if (checkout.isEmpty() || list.proposed().isEmpty()) {
            return setList(popup, list.proposing(Optional.empty()));
        }
        long id = nextId();
        CloneChange change = list.proposed().get();
        RepoPopup started = withList(popup, list.started(id));
        if (started instanceof RepoPopup.Worktrees worktrees && change instanceof CloneChange.RemoveWorktrees remove) {
            started = worktrees.withProgress(Optional.of(
                    new RepoPopup.Worktrees.Progress(0, remove.worktrees().size())));
        }
        setRepoPopup(started);
        return new Effect.ChangeClone(id, checkout.get(), change);
    }

    /**
     * The stashes: Enter on the first row types the new stash's message (Tab takes the untracked files or leaves
     * them), Enter on a stash shows its diff, a applies it, p pops it, Delete drops it. Each change asks first.
     */
    private Effect stashesCommand(RepoPopup.Stashes stashes, Command command) {
        if (stashes.diff().isPresent()) {
            PullPopup.Diff diff = stashes.diff().get();
            return switch (command) {
                case NEXT_TAB, PREVIOUS_TAB, OPEN_BROWSER, OPEN -> Effect.NONE;
                default ->
                    diffCommand(
                            diff,
                            command,
                            false,
                            changed -> setRepoPopup(stashes.withDiff(Optional.of(changed))),
                            () -> setRepoPopup(stashes.withDiff(Optional.empty())));
            };
        }
        RepoPopup.ListState<GitStash> list = stashes.list();
        Optional<Effect> common = listCommon(stashes, list, command);
        if (common.isPresent()) {
            return common.get();
        }
        if (list.input().isPresent()) {
            return switch (command) {
                case COMPLETE, NEXT_TAB -> setRepoPopup(stashes.toggledUntracked());
                case OPEN ->
                    propose(
                            stashes,
                            list,
                            new CloneChange.Stash(list.input().get().value(0), stashes.untracked()));
                default -> Effect.NONE;
            };
        }
        Optional<GitStash> selected = stashes.selected();
        return switch (command) {
            case OPEN -> {
                if (stashes.onNew()) {
                    yield setList(stashes, list.withInput(Optional.of(RepoPopup.LineInput.of("Message"))));
                }
                if (selected.isEmpty()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                setRepoPopup(stashes.withDiff(Optional.of(PullPopup.Diff.loading(id))));
                yield new Effect.LoadStashDiff(id, state.open().path().orElseThrow(), selected.get());
            }
            case APPROVE, SHOW_PICKER -> {
                if (selected.isEmpty()) {
                    yield Effect.NONE;
                }
                boolean pop = command == Command.SHOW_PICKER;
                // git refuses an apply over changes to the same files: it is still offered, git says which
                yield propose(stashes, list, new CloneChange.ApplyStash(selected.get(), pop));
            }
            case DELETE ->
                selected.isEmpty() ? Effect.NONE : propose(stashes, list, new CloneChange.DropStash(selected.get()));
            default -> Effect.NONE;
        };
    }

    /**
     * The remotes: a types a new remote's name and address (Enter on a suggestion fills them in), Delete removes the
     * remote under the cursor, e renames it, x blocks or unblocks its pushes, o opens it on GitHub and y copies its
     * address.
     */
    private Effect remotesCommand(RepoPopup.Remotes remotes, Command command) {
        RepoPopup.ListState<GitRemote> list = remotes.list();
        Optional<Effect> common = listCommon(remotes, list, command);
        if (common.isPresent()) {
            return common.get();
        }
        if (list.input().isPresent()) {
            RepoPopup.LineInput input = list.input().get();
            return switch (command) {
                case COMPLETE, NEXT_TAB -> setList(remotes, list.withInput(Optional.of(input.next())));
                case OPEN -> {
                    String name = input.value(0);
                    if (!GitRemote.validName(name)) {
                        yield setList(
                                remotes,
                                list.withInput(Optional.of(input))
                                        .withNote(Note.refused("Type a name: letters, digits, - _ or .")));
                    }
                    if (remotes.renamed().isPresent()) {
                        yield proposeRename(remotes, input, remotes.renamed().get(), name);
                    }
                    String url = input.value(1);
                    if (!GitRemote.validUrl(url)) {
                        yield setList(
                                remotes,
                                list.withNote(Note.refused("Type the remote's address, without spaces"))
                                        .withInput(Optional.of(input.next())));
                    }
                    if (list.list().stream().anyMatch(remote -> remote.name().equals(name))) {
                        yield refuse(remotes, list.withInput(Optional.of(input)), "The clone already has " + name);
                    }
                    yield propose(remotes, list, new CloneChange.AddRemote(name, url));
                }
                default -> Effect.NONE;
            };
        }
        Optional<GitRemote> selected = remotes.selected();
        return switch (command) {
            case APPROVE -> setRepoPopup(remotes.adding("", ""));
            case EDIT_TITLE ->
                selected.map(remote -> setRepoPopup(remotes.renaming(remote))).orElse(Effect.NONE);
            case OPEN ->
                remotes.suggestion()
                        .map(suggestion -> setRepoPopup(remotes.adding(suggestion.name(), suggestion.url())))
                        .orElse(Effect.NONE);
            case DELETE -> {
                if (selected.isEmpty()) {
                    yield Effect.NONE;
                }
                String name = selected.get().name();
                if (remotes.named().filter(name::equals).isPresent()) {
                    yield refuse(
                            remotes,
                            list,
                            name + " names " + state.open().repo().fullName() + ": gh-luna does not remove it");
                }
                if (list.list().size() < 2) {
                    yield refuse(remotes, list, name + " is the only remote: gh-luna does not remove it");
                }
                yield propose(remotes, list, new CloneChange.RemoveRemote(name));
            }
            case CLOSE ->
                selected.isEmpty()
                        ? Effect.NONE
                        : propose(
                                remotes,
                                list,
                                new CloneChange.BlockRemote(
                                        selected.get(), !selected.get().blocked()));
            case OPEN_BROWSER ->
                selected.flatMap(remote -> GitHubRemotes.fromUrl(remote.url()))
                        .map(repo -> browse("https://github.com/" + repo.fullName()))
                        .orElse(Effect.NONE);
            case COPY_SHA ->
                selected.<Effect>map(remote -> new Effect.Copy(remote.url(), remote.url()))
                        .orElse(Effect.NONE);
            default -> Effect.NONE;
        };
    }

    private Effect proposeRename(RepoPopup.Remotes remotes, RepoPopup.LineInput input, String name, String newName) {
        RepoPopup.ListState<GitRemote> typed = remotes.list().withInput(Optional.of(input));
        if (newName.equals(name)) {
            return refuse(remotes, typed, "Type another name: it is already " + name);
        }
        if (remotes.list().list().stream().anyMatch(remote -> remote.name().equals(newName))) {
            return refuse(remotes, typed, "The clone already has " + newName);
        }
        return propose(remotes, remotes.list(), new CloneChange.RenameRemote(name, newName));
    }

    /**
     * The worktrees: Enter opens the one under the cursor on the overview, a types a branch to add one for (Tab
     * completes it), space and Ctrl+A mark the ones to remove, Delete removes the marked ones (or the one under the
     * cursor), P prunes the ones whose folder is gone. Each change asks first, once for all of them.
     */
    private Effect worktreesCommand(RepoPopup.Worktrees worktrees, Command command) {
        RepoPopup.ListState<GitWorktree> list = worktrees.list();
        Optional<Effect> common = listCommon(worktrees, list, command);
        if (common.isPresent()) {
            return common.get();
        }
        if (list.input().isPresent()) {
            RepoPopup.LineInput input = list.input().get();
            return switch (command) {
                case COMPLETE, NEXT_TAB ->
                    worktrees
                            .completion(input.value(0))
                            .map(branch -> setList(worktrees, list.withInput(Optional.of(input.withValue(branch)))))
                            .orElse(Effect.NONE);
                case OPEN -> {
                    String branch = input.value(0);
                    if (branch.isEmpty()
                            || branch.startsWith("-")
                            || branch.chars().anyMatch(Character::isWhitespace)) {
                        yield refuse(worktrees, list.withInput(Optional.of(input)), "Type a branch name");
                    }
                    Optional<GitWorktree> holder = list.list().stream()
                            .filter(worktree ->
                                    worktree.branch().filter(branch::equals).isPresent())
                            .findFirst();
                    if (holder.isPresent()) {
                        yield refuse(
                                worktrees,
                                list,
                                branch + " is already checked out in "
                                        + holder.get().path());
                    }
                    Optional<Path> folder = worktrees.folderFor(branch);
                    if (folder.isEmpty()) {
                        yield Effect.NONE;
                    }
                    yield propose(
                            worktrees,
                            list,
                            new CloneChange.AddWorktree(
                                    folder.get(), branch, !worktrees.branches().contains(branch)));
                }
                default -> Effect.NONE;
            };
        }
        Optional<GitWorktree> selected = worktrees.selected();
        return switch (command) {
            case APPROVE -> setList(worktrees, list.withInput(Optional.of(RepoPopup.LineInput.of("Branch"))));
            case OPEN -> {
                if (worktrees.pull().isPresent()) {
                    yield refuse(worktrees, list, "A worktree opens on the overview: press Y there");
                }
                if (selected.isEmpty() || worktrees.isHere(selected.get())) {
                    yield selected.isEmpty() ? Effect.NONE : setRepoPopup(Optional.empty());
                }
                if (selected.get().prunable().isPresent()) {
                    yield refuse(worktrees, list, selected.get().path() + " is gone: P prunes it");
                }
                yield openWorktree(selected.get());
            }
            case MARK -> markWorktree(worktrees, list, selected);
            case MARK_ALL -> markAllWorktrees(worktrees, list);
            case DELETE -> {
                List<GitWorktree> targets = new ArrayList<>(worktrees.targets());
                if (targets.isEmpty()) {
                    yield Effect.NONE;
                }
                // An agent started in a marked one since: it stays, and the others can still go
                List<Kept> kept = new ArrayList<>();
                for (GitWorktree worktree : List.copyOf(targets)) {
                    agentIn(worktrees, worktree).filter(_ -> targets.size() > 1).ifPresent(why -> {
                        targets.remove(worktree);
                        kept.add(new Kept(worktree.path().toString(), why));
                    });
                }
                for (GitWorktree worktree : targets) {
                    Optional<String> refusal = worktreeRefusal(worktrees, worktree);
                    if (refusal.isPresent()) {
                        yield refuse(worktrees, list, refusal.get());
                    }
                }
                yield propose(worktrees, list, new CloneChange.RemoveWorktrees(targets, kept));
            }
            case PUSH ->
                list.list().stream().anyMatch(worktree -> worktree.prunable().isPresent())
                        ? propose(worktrees, list, new CloneChange.PruneWorktrees())
                        : refuse(worktrees, list, "No worktree has lost its folder: nothing to prune");
            case COPY_SHA ->
                selected.<Effect>map(worktree -> new Effect.Copy(
                                worktree.path().toString(), worktree.path().toString()))
                        .orElse(Effect.NONE);
            default -> Effect.NONE;
        };
    }

    /** Why an agent keeps {@code worktree}: it works there or needs the user. */
    private Optional<String> agentIn(RepoPopup.Worktrees worktrees, GitWorktree worktree) {
        return agents.state().in(worktrees.folder(worktree)).stream()
                .findFirst()
                .flatMap(AgentState::keeps);
    }

    /**
     * Why {@code worktree} cannot be removed, or nothing: the main one, one with an agent at work, the one on screen and
     * a locked one are kept.
     */
    private Optional<String> worktreeRefusal(RepoPopup.Worktrees worktrees, GitWorktree worktree) {
        if (worktree.main()) {
            return Optional.of("The main worktree is the clone itself: gh-luna does not remove it");
        }
        Optional<String> agent = agentIn(worktrees, worktree);
        if (agent.isPresent()) {
            return agent;
        }
        if (worktrees.isHere(worktree)) {
            return Optional.of("The overview shows this worktree: open another one first");
        }
        if (worktree.locked().isPresent()) {
            return Optional.of(worktree.path() + " is locked"
                    + (worktree.locked().get().isBlank()
                            ? ""
                            : " (" + worktree.locked().get() + ")")
                    + ": unlock it with git worktree unlock first");
        }
        return Optional.empty();
    }

    /** Space: marks the worktree under the cursor, or unmarks it. A worktree that cannot go is refused with why. */
    private Effect markWorktree(
            RepoPopup.Worktrees worktrees, RepoPopup.ListState<GitWorktree> list, Optional<GitWorktree> selected) {
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        GitWorktree worktree = selected.get();
        if (!worktrees.isMarked(worktree)) {
            Optional<String> refusal = worktreeRefusal(worktrees, worktree);
            if (refusal.isPresent()) {
                return refuse(worktrees, list, refusal.get());
            }
        }
        return setRepoPopup(worktrees.withMarks(List.of(worktree), !worktrees.isMarked(worktree)));
    }

    /**
     * Ctrl+A: marks every worktree that can go, or unmarks them when all of them are marked. When none can go, says why
     * for the first.
     */
    private Effect markAllWorktrees(RepoPopup.Worktrees worktrees, RepoPopup.ListState<GitWorktree> list) {
        if (list.list().isEmpty()) {
            return Effect.NONE;
        }
        List<GitWorktree> removable = list.list().stream()
                .filter(worktree -> worktreeRefusal(worktrees, worktree).isEmpty())
                .toList();
        if (removable.isEmpty()) {
            return refuse(
                    worktrees,
                    list,
                    worktreeRefusal(worktrees, list.list().getFirst()).orElseThrow());
        }
        boolean all = removable.stream().allMatch(worktrees::isMarked);
        return setRepoPopup(worktrees.withMarks(removable, !all));
    }

    /** The overview moves to another worktree of the same repository, and reads it. */
    private Effect openWorktree(GitWorktree worktree) {
        OpenRepo open = state.open();
        setOpen(open.withPath(Optional.of(worktree.path()))
                .withGit(Optional.empty())
                .withProposed(Optional.empty())
                .withNote(Optional.of(Note.info("On the worktree " + worktree.path())))
                // The files marked are those of the folder left: a commit here would name them
                .withWork(open.work()
                        .withPopup(Optional.empty())
                        .withFiles(open.work().files().withoutMarks())));
        return reloadRepo();
    }

    public void onStashes(long requestId, List<GitStash> stashes) {
        int changes = state.open() == null
                ? 0
                : state.open().git().map(git -> git.changed() + git.untracked()).orElse(0);
        updateRepoPopup(
                requestId,
                RepoPopup.Stashes.class,
                popup -> popup.with(popup.list().withItems(stashes)).withChanges(changes));
    }

    public void onRemotes(long requestId, List<GitRemote> remotes) {
        updateRepoPopup(
                requestId,
                RepoPopup.Remotes.class,
                popup -> popup.arrived(remotes, state.open().repo()));
    }

    public void onWorktrees(long requestId, List<GitWorktree> worktrees, List<String> branches) {
        updateRepoPopup(requestId, RepoPopup.Worktrees.class, popup -> popup.arrived(worktrees, branches));
    }

    public void onCloneReadFailure(long requestId, String message) {
        updateRepoPopup(
                requestId,
                RepoPopup.Stashes.class,
                popup -> popup.with(popup.list().withFailure(message)));
        updateRepoPopup(
                requestId,
                RepoPopup.Remotes.class,
                popup -> popup.with(popup.list().withFailure(message)));
        updateRepoPopup(
                requestId,
                RepoPopup.Worktrees.class,
                popup -> popup.with(popup.list().withFailure(message)));
    }

    public void onStashDiff(long requestId, List<FileDiff> files) {
        stashDiff(requestId, diff -> diff.withFiles(files));
    }

    public void onStashDiffFailure(long requestId, String message) {
        stashDiff(requestId, diff -> diff.withFailure(message));
    }

    private void stashDiff(long requestId, UnaryOperator<PullPopup.Diff> change) {
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.Stashes stashes
                && stashes.diff().filter(diff -> diff.requestId() == requestId).isPresent()) {
            setRepoPopup(stashes.withDiff(stashes.diff().map(change)));
        }
    }

    /**
     * git ran the change, or refused it: the popup stays with what it said and its list read again, and the clone is
     * read again, since a stash, a worktree or a remote changes what the overview shows.
     */
    public Effect onCloneChanged(long requestId, boolean ok, String message) {
        if (state.open() == null) {
            return Effect.NONE;
        }
        Optional<RepoPopup> popup = state.open().work().popup();
        Optional<RepoPopup.ListState<?>> list = AppState.listOf(popup.orElse(null));
        if (list.isEmpty() || list.get().running().filter(id -> id == requestId).isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        Effect.CloneList kind = switch (popup.get()) {
            case RepoPopup.Stashes _ -> Effect.CloneList.STASHES;
            case RepoPopup.Remotes _ -> Effect.CloneList.REMOTES;
            default -> Effect.CloneList.WORKTREES;
        };
        if (kind == Effect.CloneList.REMOTES) {
            remotesChanged = true;
            state.open().path().ifPresent(trackingAsked::remove);
        }
        RepoPopup current = popup.get();
        if (current instanceof RepoPopup.Worktrees worktrees) {
            current = worktrees.withProgress(Optional.empty());
        }
        setRepoPopup(withList(current, list.get().rereading(id, new Note(ok, message))));
        List<Effect> effects = new ArrayList<>();
        effects.add(new Effect.ReadClone(id, state.open().path().orElseThrow(), kind));
        if (!isBusy(state.open())) {
            effects.add(reloadClone());
        }
        return new Effect.Batch(effects);
    }

    /** How many of a worktree removal have ended, while git runs it. Dropped unless the popup still waits for it. */
    public void onCloneProgress(long requestId, int done, int total) {
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.Worktrees worktrees
                && worktrees.list().running().filter(id -> id == requestId).isPresent()) {
            setRepoPopup(worktrees.withProgress(Optional.of(new RepoPopup.Worktrees.Progress(done, total))));
        }
    }

    // Branch picker and file viewer

    /** The key b: the branch picker, once git lists the branches. A clone with local changes is refused first. */
    private Effect openBranches() {
        OpenRepo open = state.open();
        if (open.running().isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        // Changes do not keep the picker closed: a new branch takes them along, only a switch refuses them
        Optional<String> refusal = RepoPlan.createBranchRefusal(open);
        if (refusal.isPresent()) {
            setOpen(open.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        long id = nextId();
        String current = open.git().map(GitStatus::branch).orElse("");
        setOpen(open.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withWork(open.work().withPopup(Optional.of(RepoPopup.Branches.loading(id, current)))));
        return Effect.all(new Effect.LoadBranches(id, open.path().orElseThrow()), agents.readCheckouts());
    }

    /**
     * Enter on a file of the clone, or of the branch on GitHub: shows it, read-only. A Markdown file, whatever its
     * folder and the case of its extension, is laid out. Nothing is written.
     */
    private Effect openFile(String path) {
        OpenRepo open = state.open();
        long id = nextId();
        boolean markdown = Readmes.markdown(path);
        if (open.path().isEmpty()) {
            RemoteFiles remote = open.work().remote();
            if (remote.commit().isEmpty()) {
                return Effect.NONE;
            }
            String commit = remote.commit().get();
            setOpen(open.withWork(
                    open.work().withPopup(Optional.of(RepoPopup.File.onGitHub(id, path, commit, markdown)))));
            return new Effect.ReadRemoteFile(id, open.repo(), path, commit);
        }
        setOpen(open.withWork(open.work().withPopup(Optional.of(RepoPopup.File.loading(id, path, markdown)))));
        return new Effect.ReadFile(id, open.path().orElseThrow(), path);
    }

    /**
     * A file opened at a line, from 0, by a jump: a match of the search, or a line of the clone's diff. The tree shows
     * the file under its cursor, and Esc in the viewer goes back to {@code back}.
     */
    private Effect openFileAt(String path, int line, Optional<RepoPopup> back) {
        setFiles(state.open().work().files().revealed(path));
        Effect read = openFile(path);
        state.open()
                .work()
                .popup()
                .filter(RepoPopup.File.class::isInstance)
                .map(RepoPopup.File.class::cast)
                .ifPresent(file ->
                        setRepoPopup(file.at(line, AppView.readerRows(height)).withBack(back)));
        return read;
    }

    // File finder and text search

    /** Whether the overview lists only a part of the branch on GitHub, the rest still being read. */
    private boolean readingRemoteFiles() {
        OpenRepo open = state.open();
        return open.path().isEmpty() && open.work().remote().extent() == ContentClient.Extent.READING;
    }

    /** / on the overview: the tree's files, found by a typed name. */
    private Effect openFinder() {
        List<String> paths = state.open().work().files().paths();
        if (paths.isEmpty()) {
            return Effect.NONE;
        }
        setOpen(state.open().withNote(Optional.empty()));
        return setRepoPopup(RepoPopup.FindFile.of(paths, readingRemoteFiles()));
    }

    /**
     * Typing filters the files, the arrows choose, Enter shows the one under the cursor and leaves the tree on it. Esc
     * clears the name typed, then closes.
     */
    private Effect findFileCommand(RepoPopup.FindFile find, Command command) {
        int page = Math.max(1, AppView.readerRows(height) - 2);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(find.moved(-1));
            case MOVE_DOWN -> setRepoPopup(find.moved(1));
            case PAGE_UP -> setRepoPopup(find.moved(-page));
            case PAGE_DOWN -> setRepoPopup(find.moved(page));
            case HOME -> setRepoPopup(find.moved(-FAR));
            case END -> setRepoPopup(find.moved(FAR));
            case BACKSPACE ->
                find.filter().isEmpty() ? Effect.NONE : setRepoPopup(find.withFilter(erasedFrom(find.filter())));
            case CLOSE_OVERLAY ->
                find.filter().isEmpty() ? setRepoPopup(Optional.empty()) : setRepoPopup(find.withFilter(""));
            case OPEN ->
                find.selected()
                        .map(match -> {
                            setRepoPopup(Optional.empty());
                            setFiles(state.open().work().files().revealed(match.path()));
                            return openFile(match.path());
                        })
                        .orElse(Effect.NONE);
            default -> Effect.NONE;
        };
    }

    /** g on the overview: git searches the files of a clone on disk, GitHub's code search those of any other repository. */
    private Effect openSearch() {
        OpenRepo open = state.open();
        if (open.path().isEmpty()) {
            return searchCodeOf(open.repo());
        }
        setOpen(open.withNote(Optional.empty()));
        return setRepoPopup(RepoPopup.Search.EMPTY);
    }

    /**
     * Typing writes the text, Enter searches it, and once the matches are those of the text typed, Enter shows the file
     * of the one under the cursor at its line. Esc clears the text, then closes.
     */
    private Effect searchCommand(RepoPopup.Search search, Command command) {
        int page = Math.max(1, AppView.readerRows(height) - 3);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(search.moved(-1));
            case MOVE_DOWN -> setRepoPopup(search.moved(1));
            case PAGE_UP -> setRepoPopup(search.moved(-page));
            case PAGE_DOWN -> setRepoPopup(search.moved(page));
            case HOME -> setRepoPopup(search.moved(-FAR));
            case END -> setRepoPopup(search.moved(FAR));
            case BACKSPACE ->
                search.query().isEmpty() ? Effect.NONE : setRepoPopup(search.withQuery(erasedFrom(search.query())));
            case CLOSE_OVERLAY ->
                search.query().isEmpty() ? setRepoPopup(Optional.empty()) : setRepoPopup(search.cleared());
            case OPEN -> {
                if (search.current()) {
                    yield search.selected()
                            .map(match -> openFileAt(match.path(), match.line() - 1, Optional.of(search)))
                            .orElse(Effect.NONE);
                }
                if (search.query().isBlank() || state.open().path().isEmpty()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                RepoPopup.Search next = search.searching(id);
                setRepoPopup(next);
                yield new Effect.SearchFiles(
                        id, state.open().path().get(), next.searched().orElseThrow());
            }
            default -> Effect.NONE;
        };
    }

    public void onSearch(long requestId, GrepMatch.Found found) {
        updateRepoPopup(requestId, RepoPopup.Search.class, search -> search.withFound(found));
    }

    public void onSearchFailure(long requestId, String message) {
        updateRepoPopup(
                requestId, RepoPopup.Search.class, search -> search.withFailure("Cannot search the files: " + message));
    }

    /**
     * The key R on the overview: the whole README in the file viewer, from the text the tile holds, whatever row the
     * tree is on. Nothing is read again.
     */
    private Effect openReadme() {
        OpenRepo open = state.open();
        ReadmeTile tile = open.work().readme();
        if (open.proposed().isPresent() || tile.readme().isEmpty()) {
            if (tile.read() && tile.failure().isEmpty() && open.proposed().isEmpty()) {
                setOpen(open.withNote(Optional.of(Note.info("No README to read."))));
            }
            return Effect.NONE;
        }
        ContentClient.Readme readme = tile.readme().get();
        Optional<String> commit = open.path().isEmpty() ? open.work().remote().commit() : Optional.empty();
        if (open.path().isEmpty() && commit.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        RepoPopup.File file = commit.isPresent()
                ? RepoPopup.File.onGitHub(id, readme.path(), commit.get(), tile.markdown())
                : RepoPopup.File.loading(id, readme.path(), tile.markdown());
        setOpen(open.withNote(Optional.empty())
                .withWork(open.work().withPopup(Optional.of(file.withText(readme.text())))));
        return Effect.NONE;
    }

    /** The key v on the overview of a clone: what it changes, read from git each time. Nothing is staged. */
    private Effect openLocalDiff() {
        OpenRepo open = state.open();
        if (open.path().isEmpty() || open.proposed().isPresent()) {
            return Effect.NONE;
        }
        long id = nextId();
        setOpen(open.withNote(Optional.empty())
                .withWork(open.work().withPopup(Optional.of(RepoPopup.Changes.loading(id)))));
        return new Effect.LoadLocalDiff(id, open.path().get());
    }

    /** The changes of the clone: the diff opens at the file under the cursor in the tree, when that one changed. */
    public void onLocalDiff(long requestId, List<FileDiff> files) {
        Optional<String> selected = state.open() == null
                ? Optional.empty()
                : state.open().work().files().selected().map(row -> row.node().path());
        updateRepoPopup(requestId, RepoPopup.Changes.class, changes -> {
            if (changes.diff().files().isPresent()) {
                int rows = DiffText.layout(files, AppView.readerTextWidth(width), false)
                        .rows()
                        .size();
                return new RepoPopup.Changes(
                        changes.diff().rereadAs(files, AppView.diffRows(height, changes.diff()), rows));
            }
            PullPopup.Diff diff = changes.diff().withFiles(files);
            int index = selected.map(
                            path -> files.stream().map(FileDiff::path).toList().indexOf(path))
                    .orElse(-1);
            if (index < 0) {
                return new RepoPopup.Changes(diff);
            }
            DiffText.Layout layout = DiffText.layout(files, AppView.readerTextWidth(width), false);
            return new RepoPopup.Changes(diff.openedAt(
                    layout.fileStarts().get(index),
                    AppView.diffRows(height, diff),
                    layout.rows().size()));
        });
    }

    public void onLocalDiffFailure(long requestId, String message) {
        updateRepoPopup(
                requestId,
                RepoPopup.Changes.class,
                changes -> new RepoPopup.Changes(changes.diff().withFailure(message)));
    }

    /** The diff of the clone: the keys of the pull request's diff, without its commits or GitHub. */
    private Effect localDiffCommand(RepoPopup.Changes changes, Command command) {
        if (command == Command.OPEN) {
            Optional<DiffText.Anchor> line = DiffText.layout(changes.diff(), AppView.readerTextWidth(width), false)
                    .fileLineAt(changes.diff().cursor());
            if (line.isPresent()) {
                return openFileAt(line.get().path(), line.get().line() - 1, Optional.of(changes));
            }
        }
        return switch (command) {
            case NEXT_TAB, PREVIOUS_TAB, OPEN_BROWSER -> Effect.NONE;
            default ->
                diffCommand(
                        changes.diff(),
                        command,
                        false,
                        diff -> setRepoPopup(new RepoPopup.Changes(diff)),
                        () -> setRepoPopup(Optional.empty()));
        };
    }

    // Marks, commit and new pull request

    /** The paths git reports a change for: the files space may mark. */
    private Set<String> changedPaths() {
        return state.open().git().map(git -> git.files().keySet()).orElse(Set.of());
    }

    /** Space on the overview: marks the changed file under the cursor for the next commit, or every one in a folder. */
    private Effect markFile() {
        if (state.open().path().isEmpty()) {
            return Effect.NONE;
        }
        RepoWork work = state.open().work();
        FileTree files = work.files();
        FileTree marked = files.toggledMark(changedPaths());
        if (marked == files) {
            boolean folder = files.selected().map(row -> row.node().directory()).orElse(false);
            setOpen(state.open()
                    .withNote(Optional.of(Note.info(
                            folder ? "Nothing changed in this folder to mark" : "Only a changed file can be marked"))));
            return Effect.NONE;
        }
        setOpen(state.open().withWork(work.withFiles(marked)));
        return Effect.NONE;
    }

    private Effect offerDiscard() {
        OpenRepo open = state.open();
        List<String> paths = open.work().files().selectedChanges(changedPaths());
        if (paths.isEmpty()) return Effect.NONE;
        GitStatus git = open.git().orElseThrow();
        Optional<String> refusal = RepoPlan.cloneRefusal(open);
        if (paths.stream().anyMatch(path -> git.files().get(path) == FileChange.CONFLICTED)) {
            refusal = Optional.of("Finish or abort the merge before discarding conflicts");
        }
        if (refusal.isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        return setRepoPopup(new RepoPopup.Discard(git, paths, 0, Optional.empty()));
    }

    private Effect discardCommand(RepoPopup.Discard plan, Command command) {
        if (command == Command.QUIT) return Effect.QUIT;
        if (plan.running().isPresent()) return Effect.NONE;
        if (command == Command.CLOSE_OVERLAY) return setRepoPopup(Optional.empty());
        if (command == Command.OPEN && RepoPlan.cloneRefusal(state.open()).isEmpty()) {
            long id = nextId();
            setRepoPopup(new RepoPopup.Discard(plan.status(), plan.paths(), plan.offset(), Optional.of(id)));
            return new Effect.Discard(id, state.open().path().orElseThrow(), plan);
        }
        int delta = switch (command) {
            case MOVE_DOWN -> 1;
            case MOVE_UP -> -1;
            default -> 0;
        };
        return setRepoPopup(new RepoPopup.Discard(
                plan.status(),
                plan.paths(),
                Math.clamp(plan.offset() + delta, 0, plan.last(height)),
                Optional.empty()));
    }

    public Effect onDiscarded(long id, Note note) {
        OpenRepo open = state.open();
        if (open == null
                || !(open.work().popup().orElse(null) instanceof RepoPopup.Discard plan)
                || plan.running().filter(request -> request == id).isEmpty()) return Effect.NONE;
        RepoWork work = open.work().withPopup(Optional.empty());
        if (note.ok()) work = work.withFiles(work.files().unmarked(plan.paths()));
        setOpen(open.withWork(work).withNote(Optional.of(note)));
        return isBusy(state.open()) ? Effect.NONE : reloadClone();
    }

    private boolean canRewrite(OpenRepo open) {
        return open.path().isPresent()
                && open.info().orElse(null) instanceof RepoInfo.Details details
                && !details.defaultBranch().isBlank()
                && !RepoPlan.onDefaultBranch(open)
                && open.git().filter(g -> !g.detached() && g.pull().isEmpty()).isPresent();
    }

    /** C on the overview: the commit form, for the marked files or, with none marked, every change. */
    private Effect openCommit() {
        OpenRepo open = state.open();
        Optional<String> refusal = canRewrite(open) ? Optional.empty() : RepoPlan.commitRefusal(open);
        if (refusal.isPresent()) {
            setOpen(open.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        Set<String> changed = changedPaths();
        List<String> marked = open.work().files().markedAmong(changed);
        GitStatus git = open.git().orElseThrow();
        setOpen(open.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withWork(
                        open.work().withPopup(Optional.of(RepoPopup.Commit.of(git.branch(), marked, changed.size())))));
        return Effect.NONE;
    }

    /**
     * The commit form: Tab moves between the subject, details and amend option, Ctrl+S proposes the commit, Enter in the
     * confirmation runs it. Esc with edits asks first.
     */
    private Effect commitCommand(RepoPopup.Commit commit, Command command) {
        if (commit.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (commit.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> startCommit(commit);
                case CLOSE_OVERLAY -> setRepoPopup(commit.withProposed(false));
                default -> Effect.NONE;
            };
        }
        RepoPopup.Message message = commit.message();
        if (command == Command.MARK && commit.focus() == RepoPopup.Field.AMEND) {
            if (commit.amend().isPresent()) return setRepoPopup(commit.toggled(Optional.empty()));
            if (!canRewrite(state.open()))
                return setRepoPopup(commit.withNote("Cannot amend on the default or an unknown branch"));
            long id = nextId();
            setRepoPopup(commit.started(id));
            return new Effect.LoadHead(id, state.open().path().orElseThrow());
        }
        if (command == Command.SAVE
                && commit.paths().isEmpty()
                && commit.amend().isPresent()
                && !message.changed()) return setRepoPopup(commit.withNote("Nothing to amend"));
        if (command == Command.SAVE && commit.amend().isEmpty() && commit.changed() == 0)
            return setRepoPopup(commit.withNote("No changes. Use Tab and space to amend"));
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case SAVE ->
                message.title().text().isBlank()
                        ? setRepoPopup(commit.focused(RepoPopup.Field.TITLE).withNote("A commit needs a message"))
                        : setRepoPopup(commit.withProposed(true));
            case CLOSE_OVERLAY -> {
                if (message.changed() && !message.discarding()) {
                    yield setRepoPopup(commit.withMessage(message.askingToDiscard()));
                }
                yield setRepoPopup(Optional.empty());
            }
            case NEXT_TAB, PREVIOUS_TAB -> {
                List<RepoPopup.Field> fields =
                        List.of(RepoPopup.Field.TITLE, RepoPopup.Field.BODY, RepoPopup.Field.AMEND);
                yield setRepoPopup(commit.focused(
                        fields.get((fields.indexOf(commit.focus()) + (command == Command.NEXT_TAB ? 1 : 2)) % 3)));
            }
            default -> {
                if (commit.focus() == RepoPopup.Field.TITLE
                        && (command == Command.OPEN || command == Command.MOVE_DOWN)) {
                    yield setRepoPopup(commit.focused(RepoPopup.Field.BODY));
                }
                if (commit.focus() == RepoPopup.Field.BODY && command == Command.MOVE_UP && atTop(message.body())) {
                    yield setRepoPopup(commit.focused(RepoPopup.Field.TITLE));
                }
                if (commit.focus() == RepoPopup.Field.AMEND) yield Effect.NONE;
                yield editMessage(message, commit.focus(), command)
                        .map(edited -> setRepoPopup(commit.withMessage(edited)))
                        .orElse(Effect.NONE);
            }
        };
    }

    public void onAmendHead(long id, Git.Head head) {
        if (state.repoPopup().orElse(null) instanceof RepoPopup.Commit commit
                && commit.running().filter(request -> request == id).isPresent()) {
            setRepoPopup(
                    commit.branch().equals(head.branch())
                            ? commit.toggled(Optional.of(head))
                            : commit.withNote("Branch changed"));
        }
    }

    /** Enter in the commit's confirmation: the only place a commit is made. */
    private Effect startCommit(RepoPopup.Commit commit) {
        OpenRepo open = state.open();
        Optional<String> refusal = commit.amend().isPresent()
                ? (canRewrite(open) ? Optional.empty() : Optional.of("Cannot amend this branch"))
                : RepoPlan.commitRefusal(open);
        if (refusal.isPresent()) {
            return setRepoPopup(commit.withNote(refusal.get()));
        }
        long id = nextId();
        setRepoPopup(commit.started(id));
        return new Effect.CommitChanges(
                id, open.path().orElseThrow(), commit.message().full(), commit.paths(), commit.amend());
    }

    /** git made the commit: the form closes, the marks go, and the clone is read again. */
    public Effect onCommitted(long requestId, String text) {
        OpenRepo open = state.open();
        if (open == null
                || !(open.work().popup().orElse(null) instanceof RepoPopup.Commit commit)
                || commit.running().filter(id -> id == requestId).isEmpty()) {
            return Effect.NONE;
        }
        setOpen(open.withNote(Optional.of(new Note(true, text)))
                .withWork(open.work()
                        .withPopup(Optional.empty())
                        .withFiles(open.work().files().withoutMarks())));
        return isBusy(state.open()) ? Effect.NONE : reloadClone();
    }

    /** git refused the commit, or a hook did: the form stays, with the reason, so nothing typed is lost. */
    public void onCommitRefused(long requestId, String message) {
        OpenRepo open = state.open();
        if (open != null
                && open.work().popup().orElse(null) instanceof RepoPopup.Commit commit
                && commit.running().filter(id -> id == requestId).isPresent()) {
            setRepoPopup(commit.withNote(message));
        }
    }

    /** A new pull request from the checked-out branch, or between two branches on GitHub. */
    private Effect openNewPull() {
        OpenRepo open = state.open();
        if (repoPullList()
                && open.path().isEmpty()
                && RepoPlan.defaultBranch(open).isPresent()) {
            String branch = RepoPlan.defaultBranch(open).orElseThrow();
            long id = nextId();
            setRepoPopup(RepoPopup.GitHubBranches.loading(id, branch, Optional.empty())
                    .pickingPullBranch(Optional.empty()));
            return new Effect.LoadGitHubBranches(id, open.repo(), branch);
        }
        Optional<String> refusal = RepoPlan.pullRefusal(open);
        if (refusal.isPresent()) {
            setOpen(open.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            if (open.work().section() != Section.OVERVIEW) {
                setOpen(state.open().withWork(state.open().work().withSection(Section.OVERVIEW)));
            }
            return Effect.NONE;
        }
        RepoInfo.Details details = (RepoInfo.Details) open.info().orElseThrow();
        String branch = open.git().orElseThrow().branch();
        long id = nextId();
        setOpen(open.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withWork(open.work().withPopup(Optional.of(RepoPopup.NewPull.loading(id, open.repo(), branch)))));
        return new Effect.LoadPullForm(
                id,
                open.path().orElseThrow(),
                open.repo(),
                details.defaultBranch(),
                details.fork() ? details.parent() : Optional.empty());
    }

    /**
     * What the new pull request starts from: the targets, the fork's parent first, then the title of the last commit
     * and the template, or the rest of the commit's message when there is no template.
     */
    public void onPullForm(
            long requestId, List<RepoPopup.NewPull.Target> targets, Optional<String> template, Optional<String> last) {
        String message = last.orElse("");
        int newline = message.indexOf('\n');
        String title = newline < 0 ? message : message.substring(0, newline);
        String rest = newline < 0 ? "" : message.substring(newline + 1).strip();
        RepoPopup.Message text = RepoPopup.Message.of(title.strip(), template.orElse(rest));
        updateRepoPopup(requestId, RepoPopup.NewPull.class, pull -> pull.loaded(targets, text));
    }

    public void onPullFormFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.NewPull.class, pull -> pull.withFailure(message));
    }

    /**
     * The new pull request form: Tab moves between the title, the description, the target and the base branch; ← and →
     * switch the target. Ctrl+S proposes it, Enter in the confirmation sends it. Esc with edits asks first.
     */
    private Effect newPullCommand(RepoPopup.NewPull pull, Command command) {
        if (pull.running().isPresent() || !pull.writing() && !pull.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case CLOSE_OVERLAY -> pull.running().isPresent() ? Effect.NONE : setRepoPopup(Optional.empty());
                default -> Effect.NONE;
            };
        }
        if (pull.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> createPull(pull);
                case CLOSE_OVERLAY -> setRepoPopup(pull.withProposed(false));
                default -> Effect.NONE;
            };
        }
        Optional<Effect> picked = completionKey(pull, command, this::completingEdited);
        if (picked.isPresent()) {
            return picked.get();
        }
        RepoPopup.Message message = pull.message();
        List<RepoPopup.Field> order =
                List.of(RepoPopup.Field.TITLE, RepoPopup.Field.BODY, RepoPopup.Field.TARGET, RepoPopup.Field.BASE);
        int at = order.indexOf(pull.focus());
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case SAVE -> {
                Optional<String> refusal = pull.refusal();
                yield refusal.isPresent()
                        ? setRepoPopup(pull.withNote(refusal.get()))
                        : setRepoPopup(pull.withProposed(true));
            }
            case CLOSE_OVERLAY -> {
                if (message.changed() && !message.discarding()) {
                    yield setRepoPopup(pull.withMessage(message.askingToDiscard()));
                }
                yield setRepoPopup(Optional.empty());
            }
            case NEXT_TAB -> setRepoPopup(pull.focused(order.get((at + 1) % order.size())));
            case PREVIOUS_TAB -> setRepoPopup(pull.focused(order.get(Math.floorMod(at - 1, order.size()))));
            default -> {
                if (pull.focus() == RepoPopup.Field.TARGET) {
                    yield switch (command) {
                        case FOLD -> setRepoPopup(pull.switched(-1));
                        case UNFOLD -> setRepoPopup(pull.switched(1));
                        case OPEN, MOVE_DOWN -> setRepoPopup(pull.focused(RepoPopup.Field.BASE));
                        case MOVE_UP -> setRepoPopup(pull.focused(RepoPopup.Field.BODY));
                        default -> Effect.NONE;
                    };
                }
                if (pull.focus() == RepoPopup.Field.BASE) {
                    if (command == Command.MOVE_UP) {
                        yield setRepoPopup(pull.focused(RepoPopup.Field.TARGET));
                    }
                    yield editLine(pull.base(), command)
                            .map(base -> setRepoPopup(pull.withBase(base)))
                            .orElse(Effect.NONE);
                }
                if (pull.focus() == RepoPopup.Field.TITLE
                        && (command == Command.OPEN || command == Command.MOVE_DOWN)) {
                    yield setRepoPopup(pull.focused(RepoPopup.Field.BODY));
                }
                if (pull.focus() == RepoPopup.Field.BODY && command == Command.MOVE_UP && atTop(message.body())) {
                    yield setRepoPopup(pull.focused(RepoPopup.Field.TITLE));
                }
                yield editMessage(message, pull.focus(), command)
                        .map(edited -> completingEdited(pull.withMessage(edited)))
                        .orElse(Effect.NONE);
            }
        };
    }

    private Effect typeIntoPull(RepoPopup.NewPull pull, String text) {
        return switch (pull.focus()) {
            case TARGET -> Effect.NONE;
            // A branch name has no spaces
            case BASE -> setRepoPopup(pull.withBase(pull.base().typed(text.replaceAll("\\s+", ""))));
            default -> completingEdited(pull.withMessage(typed(pull.message(), pull.focus(), text)));
        };
    }

    /** Enter in the confirmation: the only place a pull request is sent to GitHub. */
    private Effect createPull(RepoPopup.NewPull pull) {
        Optional<RepoPopup.NewPull.Target> target = pull.chosen();
        if (pull.refusal().isPresent() || target.isEmpty()) {
            return setRepoPopup(pull.withProposed(false));
        }
        long id = nextId();
        setRepoPopup(pull.started(id));
        RepoPopup.Message message = pull.message();
        return new Effect.CreatePull(
                id,
                target.get().repo(),
                new PullDraft(
                        message.title().text().strip(),
                        message.body().text().strip(),
                        pull.head(),
                        pull.base().text().strip()));
    }

    /**
     * GitHub opened the pull request. One in this repository opens on its screen, and the list is read again; one in
     * the fork's parent is named in the overview, since it lives in another repository.
     */
    private void showReverted(PullClient.Reverted reverted) {
        RepoRef repo = state.open().repo();
        state.picker()
                .login()
                .ifPresent(login -> setDashboard(state.dashboard()
                        .withOpened(new WorkItem(
                                WorkItem.Kind.PULL_REQUEST,
                                repo,
                                reverted.number(),
                                reverted.title(),
                                login,
                                WorkItem.State.OPEN,
                                false,
                                Optional.empty(),
                                List.of(),
                                now(),
                                reverted.url(),
                                Map.of(),
                                false,
                                Family.NONE,
                                List.of()))));
    }

    public Effect onPullCreated(long requestId, RepoRef repo, PullDraft.Created created) {
        OpenRepo open = state.open();
        if (open == null
                || !(open.work().popup().orElse(null) instanceof RepoPopup.NewPull pull)
                || pull.running().filter(id -> id == requestId).isEmpty()) {
            return Effect.NONE;
        }
        countAuthorsAgain();
        state.picker()
                .login()
                .ifPresent(login -> setDashboard(state.dashboard()
                        .withOpened(new WorkItem(
                                WorkItem.Kind.PULL_REQUEST,
                                repo,
                                created.number(),
                                pull.message().title().text().strip(),
                                login,
                                WorkItem.State.OPEN,
                                false,
                                Optional.empty(),
                                List.of(),
                                now(),
                                created.url(),
                                Map.of(),
                                false,
                                Family.NONE,
                                List.of()))));
        if (!repo.equals(open.repo())) {
            setOpen(open.withNote(Optional.of(new Note(
                            true,
                            "Opened " + repo.fullName() + "#" + created.number() + ": f opens " + repo.fullName())))
                    .withWork(open.work().withPopup(Optional.empty())));
            return Effect.NONE;
        }
        setOpen(open.withWork(open.work()
                .withPopup(Optional.empty())
                .withSection(Section.PULLS)
                .withPull(Optional.of(PullScreen.opening(created.number(), false)
                        .withNote(Optional.of(new Note(true, "Opened #" + created.number())))))));
        return new Effect.Batch(List.of(loadPull(PullScreen.Part.all()), loadWork()));
    }

    /** GitHub refused the pull request: the form stays, with GitHub's reason. */
    public void onPullRefused(long requestId, String message) {
        OpenRepo open = state.open();
        if (open != null
                && open.work().popup().orElse(null) instanceof RepoPopup.NewPull pull
                && pull.running().filter(id -> id == requestId).isPresent()) {
            setRepoPopup(pull.withNote(message));
        }
    }

    /** Whether the text cursor is on the first row of the text, so ↑ goes to the title. */
    private boolean atTop(TextEdit edit) {
        int width = AppView.bodyTextWidth(this.width);
        return edit.row() == 0 && TextEdit.chunkOf(TextEdit.starts(edit.lines().getFirst(), width), edit.column()) == 0;
    }

    /** A key in a message: the title as a line, the text as the comment composer edits it. Empty for any other key. */
    private Optional<RepoPopup.Message> editMessage(RepoPopup.Message message, RepoPopup.Field focus, Command command) {
        if (focus == RepoPopup.Field.TITLE) {
            return editLine(message.title(), command).map(message::withTitle);
        }
        int width = AppView.bodyTextWidth(this.width);
        int page = Math.max(1, AppView.newIssueRows(height));
        TextEdit edit = message.body();
        TextEdit next = edited(edit, command, width, page);
        return Optional.ofNullable(next).map(message::withBody);
    }

    private static Optional<PullPopup.Title> editLine(PullPopup.Title title, Command command) {
        return Optional.ofNullable(
                switch (command) {
                    case FOLD -> title.left();
                    case UNFOLD -> title.right();
                    case HOME -> title.home();
                    case END -> title.end();
                    case BACKSPACE -> title.backspace();
                    case DELETE -> title.delete();
                    default -> null;
                });
    }

    /** Text typed or pasted into a message: a title stays on one line. */
    private static RepoPopup.Message typed(RepoPopup.Message message, RepoPopup.Field focus, String text) {
        return focus == RepoPopup.Field.TITLE
                ? message.withTitle(message.title().typed(text.replaceAll("\\R+", " ")))
                : message.withBody(message.body().typed(text));
    }

    /** The branches git listed: then GitHub is asked for the pull requests from those it was not asked about yet. */
    public Effect onBranches(long requestId, List<GitBranch> branches) {
        Path here = state.open() == null
                ? cloneRoot
                : state.open().path().orElse(state.open().root());
        updateRepoPopup(requestId, RepoPopup.Branches.class, picker -> picker.arrived(branches, here));
        return branchPicker()
                .filter(picker -> picker.requestId() == requestId)
                .map(this::askBranchPulls)
                .orElse(Effect.NONE);
    }

    private Optional<RepoPopup.Branches> branchPicker() {
        return state.open() == null
                ? Optional.empty()
                : state.open()
                        .work()
                        .popup()
                        .filter(RepoPopup.Branches.class::isInstance)
                        .map(RepoPopup.Branches.class::cast);
    }

    /**
     * Asks GitHub for the pull requests from the branches not asked about yet: in the repository and, for a fork, in
     * its parent, from heads that the owners of the clone's GitHub remotes hold.
     */
    private Effect askBranchPulls(RepoPopup.Branches picker) {
        OpenRepo open = state.open();
        Optional<RepoInfo.Details> details =
                open.info().filter(RepoInfo.Details.class::isInstance).map(RepoInfo.Details.class::cast);
        List<String> names =
                picker.pullsToAsk(details.map(RepoInfo.Details::defaultBranch).orElse(""));
        if (names.isEmpty()) {
            return Effect.NONE;
        }
        List<RepoRef> repos = new ArrayList<>(List.of(open.repo()));
        details.filter(RepoInfo.Details::fork).flatMap(RepoInfo.Details::parent).ifPresent(repos::add);
        Set<String> owners = new HashSet<>();
        owners.add(open.repo().owner());
        open.git().map(GitStatus::remotes).orElse(List.of()).stream()
                .flatMap(remote -> GitHubRemotes.fromUrl(remote.url()).stream())
                .forEach(repo -> owners.add(repo.owner()));
        long id = nextId();
        setRepoPopup(picker.withPulls(picker.pulls().requesting(id, names)));
        return new Effect.LoadBranchPulls(id, repos, names, owners);
    }

    public void onBranchPulls(long requestId, List<String> asked, List<BranchPull> pulls) {
        updateBranchPulls(requestId, read -> read.answered(pulls, asked));
    }

    public void onBranchPullsFailure(long requestId, String message) {
        updateBranchPulls(requestId, read -> read.failed(message));
    }

    private void updateBranchPulls(long requestId, UnaryOperator<RepoPopup.Branches.Pulls> change) {
        branchPicker()
                .filter(picker -> picker.pulls().requestId() == requestId)
                .ifPresent(picker -> setRepoPopup(picker.withPulls(change.apply(picker.pulls()))));
        // The picker is closed while a deletion runs: it comes back with the answer
        deletedFrom = deletedFrom.map(picker ->
                picker.pulls().requestId() == requestId ? picker.withPulls(change.apply(picker.pulls())) : picker);
    }

    public void onLostCommits(long requestId, List<Integer> lost) {
        updateDeletion(requestId, deletion -> deletion.withLost(lost));
    }

    public void onLostCommitsFailure(long requestId, String message) {
        updateDeletion(
                requestId, deletion -> deletion.withFailure("Cannot tell whether the work is merged: " + message));
    }

    private void updateDeletion(long requestId, UnaryOperator<RepoPopup.Branches.Deletion> change) {
        if (state.open() == null) {
            return;
        }
        state.open()
                .work()
                .popup()
                .filter(RepoPopup.Branches.class::isInstance)
                .map(RepoPopup.Branches.class::cast)
                .filter(branches -> branches.deletion()
                        .filter(deletion -> deletion.requestId() == requestId)
                        .isPresent())
                .ifPresent(branches ->
                        setRepoPopup(branches.withDeletion(branches.deletion().map(change))));
    }

    public void onBranchesFailure(long requestId, String message) {
        updateRepoPopup(
                requestId,
                RepoPopup.Branches.class,
                picker -> picker.withFailure("Cannot list the branches: " + message));
    }

    /** The tree of the branch on GitHub, or the part of it read so far, for a repository that is still not cloned. */
    public void onRemoteTree(long requestId, ContentClient.Tree tree) {
        updateRemote(requestId, (work, remote) -> {
            RepoWork next = work.withRemote(remote.withTree(tree))
                    .withFiles(work.files().withPaths(tree.paths(), tree.folders()));
            return work.popup().orElse(null) instanceof RepoPopup.FindFile find
                    ? next.withPopup(Optional.of(
                            find.withPaths(next.files().paths(), tree.extent() == ContentClient.Extent.READING)))
                    : next;
        });
    }

    public void onRemoteTreeFailure(long requestId, String message) {
        updateRemote(
                requestId,
                (work, remote) -> work.withRemote(remote.withFailure(message)).withFiles(FileTree.EMPTY));
    }

    /** The README of the branch on GitHub, or empty when it has none. */
    public void onReadme(long requestId, Optional<ContentClient.Readme> readme) {
        updateRemote(
                requestId,
                (work, remote) -> work.withReadme(
                        work.readme().withReadme(readme, state.open().links("", Optional.empty()))));
    }

    public void onReadmeFailure(long requestId, String message) {
        updateRemote(requestId, (work, remote) -> work.withReadme(work.readme().withFailure(message)));
    }

    /** The README of the clone, read from its disk with its files, or empty when it has none. */
    public void onLocalReadme(long requestId, Optional<ContentClient.Readme> readme) {
        updateLocalReadme(
                requestId, tile -> tile.withReadme(readme, state.open().links("", Optional.empty())));
    }

    public void onLocalReadmeFailure(long requestId, String message) {
        updateLocalReadme(requestId, tile -> tile.withFailure(message));
    }

    /**
     * What the README's GitHub Actions badges say, read after the README with the same request id: from a clone or
     * from GitHub, whichever read it.
     */
    public void onBadges(long requestId, Map<String, String> badges) {
        OpenRepo open = state.open();
        if (open == null) {
            return;
        }
        boolean current = open.path().isPresent()
                ? isCurrent(requestId)
                : open.work().remote().requestId() == requestId;
        if (current) {
            setOpen(open.withWork(open.work().withReadme(open.work().readme().withBadges(badges))));
        }
    }

    /** An answer for an older read of the clone, or one that comes after the screen left the clone, is dropped. */
    private void updateLocalReadme(long requestId, UnaryOperator<ReadmeTile> change) {
        if (isCurrent(requestId) && state.open().path().isPresent()) {
            RepoWork work = state.open().work();
            setOpen(state.open().withWork(work.withReadme(change.apply(work.readme()))));
        }
    }

    /** A clone made meanwhile shows its own files: an answer from GitHub that comes after it is dropped. */
    private void updateRemote(long requestId, BiFunction<RepoWork, RemoteFiles, RepoWork> change) {
        OpenRepo open = state.open();
        if (open != null && open.path().isEmpty() && open.work().remote().requestId() == requestId) {
            setOpen(open.withWork(change.apply(open.work(), open.work().remote())));
        }
    }

    public void onFile(long requestId, String text) {
        updateRepoPopup(requestId, RepoPopup.File.class, file -> file.withText(text));
    }

    public void onFileFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.File.class, file -> file.withFailure(message));
    }

    /** Changes the popup that waits for {@code requestId}, even while another is written over it. */
    private <T extends RepoPopup> void updateRepoPopup(long requestId, Class<T> kind, UnaryOperator<T> change) {
        updateRepoPopup(
                popup -> kind.isInstance(popup) && waitsFor(popup, requestId) ? change.apply(kind.cast(popup)) : popup);
    }

    private static boolean waitsFor(RepoPopup popup, long requestId) {
        return switch (popup) {
            case RepoPopup.Branches branches -> branches.requestId() == requestId;
            case RepoPopup.File file -> file.requestId() == requestId;
            case RepoPopup.Changes changes -> changes.diff().requestId() == requestId;
            case RepoPopup.NewPull pull -> pull.requestId() == requestId;
            case RepoPopup.NewIssue issue -> issue.requestId() == requestId;
            case RepoPopup.Workflows workflows -> workflows.requestId() == requestId;
            case RepoPopup.Categories categories -> categories.requestId() == requestId;
            case RepoPopup.Run run -> run.requestId() == requestId;
            case RepoPopup.Dispatch dispatch -> dispatch.requestId() == requestId;
            case RepoPopup.ApproveRun approve -> approve.requestId() == requestId;
            case RepoPopup.Watch watch -> watch.requestId() == requestId;
            case SecurityPopup security -> security.waitsFor(requestId);
            case RepoPopup.History history -> history.commits().requestId() == requestId;
            case RepoPopup.CloneGraph clone -> clone.waitsFor(requestId);
            case RepoPopup.GitDetails details -> details.requestId() == requestId;
            case RepoPopup.CommitActivity activity -> activity.loading() && activity.requestId() == requestId;
            case RepoPopup.Compare compare -> compare.requestId() == requestId;
            case RepoPopup.GitHubBranches branches -> branches.requestId() == requestId;
            case RepoPopup.Tags tags -> tags.requestId() == requestId;
            case RepoPopup.Topics topics -> topics.requestId() == requestId;
            case RepoPopup.Settings settings -> settings.requestId() == requestId;
            case RepoPopup.Search search -> search.requestId() == requestId;
            case RepoPopup.Stashes stashes -> stashes.list().requestId() == requestId;
            case RepoPopup.Remotes remotes -> remotes.list().requestId() == requestId;
            case RepoPopup.Worktrees worktrees -> worktrees.list().requestId() == requestId;
            case RepoPopup.Stacks stacks -> stacks.requestId() == requestId;
            case RepoPopup.Rewrite _,
                    RepoPopup.Discard _,
                    RepoPopup.Commit _,
                    RepoPopup.ReleaseBase _,
                    RepoPopup.ReleasePage _,
                    RepoPopup.Rerun _,
                    RepoPopup.CancelRun _,
                    RepoPopup.NewTag _,
                    RepoPopup.CommitCompose _,
                    RepoPopup.FindFile _,
                    RepoPopup.DefaultBranch _,
                    RepoPopup.PushTarget _ -> false;
        };
    }

    private Effect setRepoPopup(RepoPopup popup) {
        return setRepoPopup(Optional.of(popup));
    }

    private Effect setRepoPopup(Optional<? extends RepoPopup> popup) {
        OpenRepo open = state.open();
        setOpen(open.withWork(open.work().withPopup(popup.map(RepoPopup.class::cast))));
        return Effect.NONE;
    }

    private Effect repoPopupCommand(RepoPopup popup, Command command) {
        return switch (popup) {
            case RepoPopup.Branches branches -> branchCommand(branches, command);
            case RepoPopup.File file -> fileCommand(file, command);
            case RepoPopup.Changes changes -> localDiffCommand(changes, command);
            case RepoPopup.Rewrite rewrite -> rewriteCommand(rewrite, command);
            case RepoPopup.Discard plan -> discardCommand(plan, command);
            case RepoPopup.Commit commit -> commitCommand(commit, command);
            case RepoPopup.NewPull pull -> newPullCommand(pull, command);
            case RepoPopup.NewIssue issue -> newIssueCommand(issue, command);
            case RepoPopup.Workflows workflows -> workflowsCommand(workflows, command);
            case RepoPopup.Categories categories ->
                discussions.categoriesCommand(categories, command, DEFAULT_PAGE_ROWS);
            case RepoPopup.Run run -> runCommand(run, command);
            case RepoPopup.Rerun rerun -> rerunCommand(rerun, command);
            case RepoPopup.CancelRun cancel -> cancelRunCommand(cancel, command);
            case RepoPopup.Watch watch -> watchCommand(watch, command);
            case SecurityPopup security -> this.security.securityCommand(security, command);
            case RepoPopup.Dispatch dispatch -> dispatchCommand(dispatch, command);
            case RepoPopup.ApproveRun approve -> approveRunCommand(approve, command);
            case RepoPopup.ReleaseBase pick -> releaseBaseCommand(pick, command);
            case RepoPopup.ReleasePage page -> releaseCommand(page, command);
            case RepoPopup.History history -> historyCommand(history, command);
            case RepoPopup.CloneGraph clone -> cloneGraphCommand(clone, command);
            case RepoPopup.GitDetails details -> gitDetailsCommand(details, command);
            case RepoPopup.CommitActivity activity -> commitActivityCommand(activity, command);
            case RepoPopup.Compare compare -> compareCommand(compare, command);
            case RepoPopup.GitHubBranches branches -> gitHubBranchesCommand(branches, command);
            case RepoPopup.Tags tags -> tagsCommand(tags, command);
            case RepoPopup.NewTag tag -> newTagCommand(tag, command);
            case RepoPopup.CommitCompose compose -> commitComposeCommand(compose, command);
            case RepoPopup.Topics topics -> topicsCommand(topics, command);
            case RepoPopup.Settings settings -> settingsCommand(settings, command);
            case RepoPopup.FindFile find -> findFileCommand(find, command);
            case RepoPopup.Search search -> searchCommand(search, command);
            case RepoPopup.DefaultBranch choice -> defaultBranchCommand(choice, command);
            case RepoPopup.PushTarget target -> pushTargetCommand(target, command);
            case RepoPopup.Stashes stashes -> stashesCommand(stashes, command);
            case RepoPopup.Remotes remotes -> remotesCommand(remotes, command);
            case RepoPopup.Worktrees worktrees -> worktreesCommand(worktrees, command);
            case RepoPopup.Stacks stacks -> stacksCommand(stacks, command);
        };
    }

    /** The key K on the pull requests tab: the repository's stacks, read each time it opens. Read-only. */
    private Effect openStacks() {
        long id = nextId();
        setRepoPopup(RepoPopup.Stacks.loading(id, false));
        return new Effect.LoadStacks(id, state.open().repo());
    }

    /**
     * The stacks popup: the arrows move, c shows or hides the stacks no longer open, r reads them again, o opens the top
     * pull request on GitHub, and Enter opens the stack popup over it. Esc closes.
     */
    private Effect stacksCommand(RepoPopup.Stacks stacks, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(stacks.moved(-1));
            case MOVE_DOWN -> setRepoPopup(stacks.moved(1));
            case HOME, PAGE_UP -> setRepoPopup(stacks.moved(-FAR));
            case END, PAGE_DOWN -> setRepoPopup(stacks.moved(FAR));
            case CHANGE_SCOPE -> setRepoPopup(stacks.withClosed(!stacks.closed()));
            case REFRESH -> readStacks(stacks);
            case OPEN_BROWSER ->
                stacks.selected()
                        .flatMap(entry -> entry.stack().top())
                        .<Effect>map(top -> new Effect.OpenUrl(
                                "https://github.com/" + state.open().repo().fullName() + "/pull/" + top.number()))
                        .orElse(Effect.NONE);
            case OPEN -> stacks.selected().map(this::openStackOf).orElse(Effect.NONE);
            case CLOSE_OVERLAY, RELATIONS -> setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /** Reads the stacks again, the ones listed kept on screen until GitHub answers. */
    private Effect readStacks(RepoPopup.Stacks stacks) {
        long id = nextId();
        setRepoPopup(new RepoPopup.Stacks(
                id, stacks.stacks(), Optional.empty(), stacks.more(), stacks.cursor(), stacks.closed()));
        return new Effect.LoadStacks(id, state.open().repo());
    }

    /**
     * Opens the top pull request of a stack with the stack popup over it, the stack read again. The stacks popup waits
     * under the pull request: Esc closes the stack popup, then the pull request, and comes back to it.
     */
    private Effect openStackOf(StackClient.Entry entry) {
        Optional<Stack.Pull> top = entry.stack().top();
        if (top.isEmpty()) {
            return Effect.NONE;
        }
        long stackId = nextId();
        PullScreen screen = PullScreen.opening(top.get().number(), false)
                .withPopup(Optional.of(new PullPopup.Stack(0)))
                .withStack(StackRead.NONE.requesting(stackId, Optional.empty()));
        OpenRepo open = state.open();
        setOpen(open.withWork(open.work().withPull(Optional.of(screen))));
        return new Effect.Batch(List.of(
                loadPull(PullScreen.Part.all()),
                new Effect.LoadStack(stackId, open.repo(), entry.stack().number())));
    }

    /** GitHub's stacks for the stacks popup: dropped when the popup was closed or read again since. */
    public void onStacks(long requestId, StackClient.Listed listed) {
        updateRepoPopup(requestId, RepoPopup.Stacks.class, stacks -> stacks.answered(listed));
    }

    public void onStacksFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.Stacks.class, stacks -> stacks.failed(message));
    }

    private Effect editLabels() {
        if (onOverview() && !state.helpVisible()) {
            return openTopics();
        }
        return popupAllowed()
                ? openLabels()
                : !state.helpVisible() && onItemList() ? openBulkLabels(Picking.LABELS) : Effect.NONE;
    }

    /**
     * I: the assignee picker, on the pull request or issue on screen, or on the marked items of a list. On the overview,
     * the commits over time and by person.
     */
    private Effect editAssignees() {
        if (onOverview() && !state.helpVisible()) {
            long id = nextId();
            setRepoPopup(RepoPopup.CommitActivity.loading(id));
            return new Effect.LoadCommitActivity(id, state.open().repo());
        }
        return popupAllowed()
                ? openAssignees()
                : !state.helpVisible() && onItemList() ? openBulkLabels(Picking.ASSIGNEES) : Effect.NONE;
    }

    // Commit history

    /**
     * The key l on the overview: the commits of the default branch, newest first, read from GitHub. A repository that is
     * not cloned lists the branch whose files the overview shows. A clone shows its own commits when GitHub did not
     * answer.
     */
    private Effect openHistory() {
        OpenRepo open = state.open();
        Optional<String> branch = open.path().isEmpty() ? shownBranch() : RepoPlan.defaultBranch(open);
        if (branch.isEmpty() && open.path().isPresent()) {
            return openCloneGraph(Optional.empty(), Optional.empty());
        }
        if (branch.isEmpty()) {
            setOpen(open.withNote(Optional.of(Note.refused("GitHub has not named the default branch yet"))));
            return Effect.NONE;
        }
        return openHistory(branch.get());
    }

    /**
     * Back to the popup a pick or a file was opened over. An answer that came meanwhile found it hidden and was dropped,
     * so what it still waits for is asked again.
     */
    private Effect backTo(Optional<RepoPopup> popup) {
        Optional<RepoPopup> left = state.open().work().popup();
        // Under the clone's commits, the history still gets its tags and what its search finds
        if (left.orElse(null) instanceof RepoPopup.CloneGraph
                || !(popup.orElse(null) instanceof RepoPopup.CommitLog log)
                || log.read().isEmpty()) {
            return showAgain(popup);
        }
        List<Effect> effects = new ArrayList<>();
        if (log instanceof RepoPopup.History history) {
            // A tag may have been made or pushed in the popup of the tags
            RepoPopup.HistoryTags tags =
                    left.orElse(null) instanceof RepoPopup.Tags ? history.tags().outdated() : history.tags();
            if (tags.pages() == 0 || tags.reading().isPresent()) {
                long id = nextId();
                effects.add(new Effect.LoadHistoryTags(id, state.open().repo(), tags.next()));
                log = history.withTags(tags.reading(id));
            }
        }
        RepoPopup.CommitLog shown = log;
        if (log.search()
                .map(CommitSearch::older)
                .filter(CommitSearch.Older::waiting)
                .isPresent()) {
            CommitSearch.Older older = log.search().get().older();
            if (older.reading().isPresent()) {
                Asked asked = askMessages(shown);
                shown = asked.log();
                effects.add(asked.effect());
            }
            if (older.readingTags().isPresent()) {
                Asked asked = askTagged(shown);
                shown = asked.log();
                effects.add(asked.effect());
            }
        }
        effects.addFirst(showAgain(Optional.of(shown)));
        return Effect.all(effects);
    }

    private Effect showAgain(Optional<RepoPopup> popup) {
        long id = nextId();
        switch (popup.orElse(null)) {
            case RepoPopup.History history
            when history.waitsForFirstPage() -> {
                return openHistory(history.branch());
            }
            case RepoPopup.History history
            when history.reading().isPresent() -> {
                setRepoPopup(history.reading(id));
                return new Effect.LoadHistory(id, state.open().repo(), history.branch(), history.pages() + 1);
            }
            case RepoPopup.Compare compare
            when compare.waitsForComparison() -> {
                return openCompare(compare.base(), compare.head(), compare.back());
            }
            case RepoPopup.Compare compare
            when compare.reading().isPresent() -> {
                return readOlder(compare);
            }
            // The checks that answered while the list was hidden were dropped
            case RepoPopup.History history
            when !history.commits().unrolled().isEmpty()
                    || !history.shown().unrolled().isEmpty() -> {
                setRepoPopup(popup);
                return Effect.all(
                        checkRollups(history.commits(), history.read()),
                        checkRollups(
                                history.shown(),
                                history.search()
                                        .map(search -> search.older().commits())
                                        .orElse(List.of())));
            }
            case RepoPopup.Compare compare
            when !compare.commits().unrolled().isEmpty() -> {
                setRepoPopup(popup);
                return checkRollups(compare.commits(), compare.read());
            }
            case RepoPopup.Changes changes
            when changes.diff().requestId() == OUTDATED -> {
                setRepoPopup(new RepoPopup.Changes(changes.diff().rereading(id)));
                return new Effect.LoadLocalDiff(id, state.open().path().orElseThrow());
            }
            case SecurityPopup security -> {
                return this.security.backToSecurity(security);
            }
            case RepoPopup.Search search
            when search.requestId() == OUTDATED -> {
                setRepoPopup(search.rereading(id));
                return new Effect.SearchFiles(
                        id, state.open().path().orElseThrow(), search.searched().orElseThrow());
            }
            case null, default -> {
                return setRepoPopup(popup);
            }
        }
    }

    private Effect openHistory(String branch) {
        long id = nextId();
        setRepoPopup(RepoPopup.History.loading(id, nextId(), branch, graphShown, searchable(branch)));
        return new Effect.LoadHistory(id, state.open().repo(), branch, 1);
    }

    /** Whether GitHub's commit search covers {@code branch}: the default branch alone, and never a fork's. */
    private boolean searchable(String branch) {
        return state.open().info().orElse(null) instanceof RepoInfo.Details details
                && !details.fork()
                && details.defaultBranch().equals(branch);
    }

    /**
     * The commits of a branch: Enter opens the diff of the one under the cursor, Esc closes the diff, then the list. A
     * move onto the last commit read asks for the next page.
     */
    private Effect historyCommand(RepoPopup.History history, Command command) {
        PullPopup.Commits commits = history.commits();
        String repoUrl = "https://github.com/" + state.open().repo().fullName();
        if (commits.diff().isPresent()) {
            PullPopup.Diff shown = commits.diff().get();
            return switch (command) {
                case NEXT_TAB, PREVIOUS_TAB -> Effect.NONE;
                case OPEN_BROWSER ->
                    shown.commit()
                            .map(commit -> browse(atLines(repoUrl + "/commit/" + commit.sha(), shown, true)))
                            .orElse(Effect.NONE);
                default ->
                    diffCommand(
                            shown,
                            command,
                            true,
                            diff -> setRepoPopup(history.with(commits.withDiff(Optional.of(diff)))),
                            () -> setRepoPopup(history.with(commits.withDiff(Optional.empty()))));
            };
        }
        Optional<Effect> searched = searchCommand(history, command);
        if (searched.isPresent()) {
            return searched.get();
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case NEXT_TAB, PREVIOUS_TAB ->
                state.open().path().isPresent() ? openCloneGraph(Optional.empty(), Optional.of(history)) : Effect.NONE;
            case BRANCHES -> openGitHubBranches(Optional.of(history));
            case CHANGE_SCOPE ->
                pickCompareSide(
                        Optional.of(history), new RepoPopup.Comparing(true, history.branch(), Optional.empty()));
            case TAGS -> openTags(history.shown().chosen(), Optional.of(history));
            case COPILOT -> {
                graphShown = !history.graphShown();
                yield setRepoPopup(history.withGraphShown(graphShown));
            }
            case MOVE_UP -> moveCommits(history, -1);
            case MOVE_DOWN -> moveCommits(history, 1);
            case PAGE_UP -> moveCommits(history, -DEFAULT_PAGE_ROWS);
            case PAGE_DOWN -> moveCommits(history, DEFAULT_PAGE_ROWS);
            case HOME -> moveCommits(history, -FAR);
            case END -> moveCommits(history, FAR);
            case COPY_SHA -> copySha(history.shown().chosen());
            case OPEN ->
                history.shown()
                        .chosen()
                        .map(commit -> commitDiff(
                                commit, diff -> setRepoPopup(history.with(commits.withDiff(Optional.of(diff))))))
                        .orElse(Effect.NONE);
            case OPEN_BROWSER ->
                browse(history.shown()
                        .chosen()
                        .map(commit -> repoUrl + "/commit/" + commit.sha())
                        .orElse(repoUrl + "/commits/" + history.branch()));
            case CLOSE_OVERLAY -> setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /**
     * The keys of the search over a list of commits, empty for the ones the list answers itself: / types the keyword,
     * Enter ends typing and searches past the commits read, Esc clears it.
     */
    private Optional<Effect> searchCommand(RepoPopup.CommitLog log, Command command) {
        return switch (command) {
            case START_FILTER -> Optional.of(setRepoPopup(log.typing(true)));
            case BACKSPACE ->
                Optional.of(
                        log.typing()
                                ? setRepoPopup(
                                        log.searching(search -> search.withKeyword(erasedFrom(search.keyword()))))
                                : Effect.NONE);
            case OPEN -> log.typing() ? Optional.of(searchOlder(log.typing(false))) : Optional.empty();
            case CLOSE_OVERLAY ->
                log.search().isPresent() ? Optional.of(setRepoPopup(log.unsearched())) : Optional.empty();
            default -> Optional.empty();
        };
    }

    /** A list of commits and the read it now waits for. */
    private record Asked(RepoPopup.CommitLog log, Effect effect) {}

    /** Enter on a keyword: the older messages, unless every commit is read, and the matching tags on other commits. */
    private Effect searchOlder(RepoPopup.CommitLog log) {
        if (log.search().isEmpty()) {
            return setRepoPopup(log);
        }
        CommitSearch search = log.search().get();
        RepoPopup.CommitLog asking = search.older().asked()
                ? log
                : log.withSearch(Optional.of(search.withOlder(CommitSearch.Older.asking(search.text()))));
        Asked messages = log.more() && log.searchable() && !search.older().messages()
                ? askMessages(asking)
                : new Asked(asking, Effect.NONE);
        Asked tagged = askTagged(messages.log());
        setRepoPopup(tagged.log());
        return Effect.all(messages.effect(), tagged.effect());
    }

    /** The next page of the messages the search finds past the commits read. */
    private Asked askMessages(RepoPopup.CommitLog log) {
        CommitSearch search = log.search().orElseThrow();
        long id = nextId();
        return new Asked(
                log.withSearch(Optional.of(search.withOlder(search.older().reading(id)))),
                new Effect.SearchCommits(
                        id,
                        state.open().repo(),
                        checkoutOf(log),
                        log instanceof RepoPopup.CloneGraph clone ? clone.only() : Optional.empty(),
                        search.text(),
                        search.older().pages() + 1));
    }

    /** The commits of the tags the search finds that are on no commit read, if any. */
    private Asked askTagged(RepoPopup.CommitLog log) {
        List<GitLog.Ref> unread = log.unreadTags();
        if (unread.isEmpty()) {
            return new Asked(log, Effect.NONE);
        }
        List<GitLog.Ref> asked = unread.subList(0, Math.min(unread.size(), CommitSearch.TAG_LIMIT));
        CommitSearch search = log.search().orElseThrow();
        long id = nextId();
        Set<String> names = asked.stream().map(GitLog.Ref::name).collect(Collectors.toSet());
        List<String> shas = log instanceof RepoPopup.History history
                ? history.tags().tags().stream()
                        .filter(tag -> names.contains(tag.name()))
                        .map(Tag::commit)
                        .distinct()
                        .toList()
                : List.of();
        return new Asked(
                log.withSearch(
                        Optional.of(search.withOlder(search.older().readingTags(id, asked.size() < unread.size())))),
                new Effect.LoadTaggedCommits(id, state.open().repo(), checkoutOf(log), asked, shas));
    }

    private Optional<Path> checkoutOf(RepoPopup.CommitLog log) {
        return log instanceof RepoPopup.CloneGraph ? state.open().path() : Optional.empty();
    }

    /** Moves in the commits shown; on the last one, the next page of the search or of the list is asked. */
    private Effect moveCommits(RepoPopup.CommitLog log, int delta) {
        RepoPopup.CommitLog moved = log.moved(delta);
        if (moved.wantsMoreFound()) {
            Asked asked = askMessages(moved);
            setRepoPopup(asked.log());
            return asked.effect();
        }
        if (!moved.wantsMore()) {
            return setRepoPopup(moved);
        }
        long id = nextId();
        return switch (moved) {
            case RepoPopup.History history -> {
                setRepoPopup(history.reading(id));
                yield new Effect.LoadHistory(id, state.open().repo(), history.branch(), history.pages() + 1);
            }
            case RepoPopup.CloneGraph clone -> {
                setRepoPopup(clone.reading(id));
                yield new Effect.LoadCloneGraph(
                        id, state.open().path().orElseThrow(), clone.only(), clone.pages() * GitLog.PAGE);
            }
        };
    }

    /** What a search found past the commits read, for the list that asked: on screen, or under the clone's commits. */
    public Effect onCommitsFound(long requestId, GitLog found) {
        boolean visible =
                shownHistory().filter(history -> searches(history, requestId)).isPresent();
        updateSearch(
                requestId,
                log -> log.withNames(found.names())
                        .searching(search -> search.found(requestId, found.commits(), found.more())));
        return visible
                ? shownHistory()
                        .map(history -> checkRollups(history.shown(), found.commits()))
                        .orElse(Effect.NONE)
                : Effect.NONE;
    }

    public void onCommitSearchFailure(long requestId, String message) {
        updateSearch(requestId, log -> log.searching(search -> search.failed(requestId, message)));
    }

    private void updateSearch(long requestId, UnaryOperator<RepoPopup.CommitLog> change) {
        updateRepoPopup(popup -> switch (popup) {
            case RepoPopup.CommitLog log when searches(log, requestId) -> change.apply(log);
            case RepoPopup.CloneGraph clone
            when clone.back().filter(history -> searches(history, requestId)).isPresent() ->
                clone.withBack((RepoPopup.History) change.apply(clone.back().get()));
            default -> popup;
        });
    }

    private static boolean searches(RepoPopup.CommitLog log, long requestId) {
        return log.search().filter(search -> search.waitsFor(requestId)).isPresent();
    }

    /** A page of GitHub's tags, for the history that asked: the next one is asked, and the commits a search now finds. */
    public Effect onHistoryTags(long requestId, BranchClient.TagPage page) {
        List<Effect> effects = new ArrayList<>();
        updateTags(requestId, history -> {
            RepoPopup.HistoryTags tags = history.tags().withPage(page);
            if (tags.wantsMore()) {
                long id = nextId();
                effects.add(new Effect.LoadHistoryTags(id, state.open().repo(), tags.next()));
                tags = tags.reading(id);
            }
            RepoPopup.History named = history.withTags(tags);
            if (named.search().filter(search -> search.older().asked()).isEmpty()) {
                return named;
            }
            Asked tagged = askTagged(named);
            effects.add(tagged.effect());
            return (RepoPopup.History) tagged.log();
        });
        return Effect.all(effects);
    }

    public void onHistoryTagsFailure(long requestId) {
        updateTags(requestId, history -> history.withTags(history.tags().failed()));
    }

    private void updateTags(long requestId, UnaryOperator<RepoPopup.History> change) {
        Predicate<RepoPopup.History> asked = history ->
                history.tags().reading().filter(id -> id == requestId).isPresent();
        updateRepoPopup(popup -> switch (popup) {
            case RepoPopup.History history when asked.test(history) -> change.apply(history);
            case RepoPopup.CloneGraph clone
            when clone.back().filter(asked).isPresent() ->
                clone.withBack(change.apply(clone.back().get()));
            default -> popup;
        });
    }

    /** The key i on the overview: the figures of the clone, or of the branch shown when there is none. */
    private Effect openGitDetails() {
        OpenRepo open = state.open();
        long id = nextId();
        setRepoPopup(RepoPopup.GitDetails.loading(id, open.path().isPresent()));
        return new Effect.LoadStats(
                id, open.repo(), open.path(), open.path().isPresent() ? RepoPlan.defaultBranch(open) : shownBranch());
    }

    /** Tab shows the clone's configuration, read the first time: / filters it, y copies the setting. */
    private Effect gitDetailsCommand(RepoPopup.GitDetails details, Command command) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (command == Command.NEXT_TAB || command == Command.PREVIOUS_TAB) {
            return switchDetails(details);
        }
        if (details.shownConfig().isEmpty()) {
            return command == Command.CLOSE_OVERLAY || command == Command.ASSIGN
                    ? setRepoPopup(Optional.empty())
                    : Effect.NONE;
        }
        RepoPopup.Config config = details.shownConfig().get();
        int page = Math.max(1, AppView.readerRows(height) - 5);
        return switch (command) {
            case MOVE_UP -> setRepoPopup(details.with(config.moved(-1)));
            case MOVE_DOWN -> setRepoPopup(details.with(config.moved(1)));
            case PAGE_UP -> setRepoPopup(details.with(config.moved(-page)));
            case PAGE_DOWN -> setRepoPopup(details.with(config.moved(page)));
            case HOME -> setRepoPopup(details.with(config.moved(-FAR)));
            case END -> setRepoPopup(details.with(config.moved(FAR)));
            case START_FILTER -> setRepoPopup(details.with(config.typing(true)));
            case OPEN -> setRepoPopup(details.with(config.typing(false)));
            case BACKSPACE ->
                config.typing()
                        ? setRepoPopup(details.with(config.withFilter(erasedFrom(config.filter()))))
                        : Effect.NONE;
            case COPY_SHA ->
                config.selected()
                        .<Effect>map(setting -> new Effect.Copy(setting.line(), setting.name()))
                        .orElse(Effect.NONE);
            case CLOSE_OVERLAY ->
                config.typing() || !config.filter().isEmpty()
                        ? setRepoPopup(details.with(config.withFilter("").typing(false)))
                        : setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    private Effect switchDetails(RepoPopup.GitDetails details) {
        if (!details.cloned()) {
            return Effect.NONE;
        }
        if (details.config().isPresent()) {
            return setRepoPopup(
                    details.with(details.config().get().typing(false)).showing(!details.onConfig()));
        }
        long id = nextId();
        setRepoPopup(details.with(RepoPopup.Config.loading(id)).showing(true));
        return new Effect.LoadGitSettings(id, state.open().path().orElseThrow());
    }

    public void onGitSettings(long requestId, List<GitSetting> settings) {
        updateConfig(requestId, config -> config.withSettings(settings));
    }

    public void onGitSettingsFailure(long requestId, String message) {
        updateConfig(requestId, config -> config.withFailure(message));
    }

    private void updateConfig(long requestId, UnaryOperator<RepoPopup.Config> change) {
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.GitDetails details
                && details.config()
                        .filter(config -> config.requestId() == requestId)
                        .isPresent()) {
            setRepoPopup(details.with(change.apply(details.config().get())));
        }
    }

    /** The figures read so far; {@code last} when no more will come. */
    public void onStats(long requestId, RepoStats stats, boolean last) {
        updateRepoPopup(requestId, RepoPopup.GitDetails.class, details -> details.withStats(stats, last));
    }

    public void onStatsFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.GitDetails.class, details -> details.withFailure(message));
    }

    /** The commits over time and by person: Tab turns the period, the arrows scroll the people, r counts again. */
    private Effect commitActivityCommand(RepoPopup.CommitActivity activity, Command command) {
        int page = AppView.peopleRows(activity, height);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case NEXT_TAB -> setRepoPopup(activity.turned(1, today()));
            case PREVIOUS_TAB -> setRepoPopup(activity.turned(-1, today()));
            case MOVE_UP -> scrollPeople(activity, -1);
            case MOVE_DOWN -> scrollPeople(activity, 1);
            case PAGE_UP -> scrollPeople(activity, -page);
            case PAGE_DOWN -> scrollPeople(activity, page);
            case HOME -> scrollPeople(activity, -FAR);
            case END -> scrollPeople(activity, FAR);
            case REFRESH, REPLY -> {
                if (activity.loading()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                setRepoPopup(activity.rereading(id));
                yield new Effect.LoadCommitActivity(id, state.open().repo());
            }
            case CLOSE_OVERLAY, ASSIGNEES -> setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    private Effect scrollPeople(RepoPopup.CommitActivity activity, int delta) {
        // From the row on screen: a terminal made taller since leaves the scroll past its end
        int from = AppView.firstPerson(activity, height);
        return setRepoPopup(
                activity.scrolledTo(AppView.firstPerson(activity.scrolledTo(Math.max(0, from + delta)), height)));
    }

    /** The day GitHub's weeks are counted back from: they start on Sunday in UTC. */
    private LocalDate today() {
        return LocalDate.ofInstant(now(), ZoneOffset.UTC);
    }

    /** The whole history by week and by person, or GitHub still counting it: for the overview, or for the popup. */
    public void onCommitActivity(long requestId, ActivityClient.Read read) {
        if (wantsCommitters(requestId)) {
            TopCommitters committers = state.open().work().committers();
            setCommitters(
                    switch (read) {
                        case ActivityClient.Read.Ready ready -> committers.answered(ready.activity(), today());
                        case ActivityClient.Read.NotReady _ -> committers.stillCounting();
                    });
            return;
        }
        updateRepoPopup(requestId, RepoPopup.CommitActivity.class, activity -> switch (read) {
            case ActivityClient.Read.Ready ready -> activity.answered(ready.activity(), today());
            case ActivityClient.Read.NotReady _ -> activity.stillCounting();
        });
    }

    public void onCommitActivityFailure(long requestId, String message) {
        if (wantsCommitters(requestId)) {
            setCommitters(state.open().work().committers().failed(message));
            return;
        }
        updateRepoPopup(requestId, RepoPopup.CommitActivity.class, activity -> activity.failed(message));
    }

    /** Tab in the history of a clone, or l without GitHub: the commits git has, of {@code only} or of every ref. */
    private Effect openCloneGraph(Optional<GitLog.Ref> only, Optional<RepoPopup.History> back) {
        long id = nextId();
        setOpen(state.open().withNote(Optional.empty()));
        setRepoPopup(RepoPopup.CloneGraph.loading(id, only, graphShown, back));
        return new Effect.LoadCloneGraph(id, state.open().path().orElseThrow(), only, 0);
    }

    /**
     * The commits of the clone: as in the history, Enter opens the diff of the one under the cursor and a move onto the
     * last one reads more. b chooses one branch or tag, Tab goes to GitHub's history.
     */
    private Effect cloneGraphCommand(RepoPopup.CloneGraph clone, Command command) {
        PullPopup.Commits commits = clone.commits();
        String repoUrl = "https://github.com/" + state.open().repo().fullName();
        if (commits.diff().isPresent()) {
            PullPopup.Diff shown = commits.diff().get();
            return switch (command) {
                case NEXT_TAB, PREVIOUS_TAB -> Effect.NONE;
                case OPEN_BROWSER ->
                    shown.commit()
                            .map(commit -> browse(atLines(repoUrl + "/commit/" + commit.sha(), shown, false)))
                            .orElse(Effect.NONE);
                default ->
                    diffCommand(
                            shown,
                            command,
                            false,
                            diff -> setRepoPopup(clone.with(commits.withDiff(Optional.of(diff)))),
                            () -> setRepoPopup(clone.with(commits.withDiff(Optional.empty()))));
            };
        }
        if (clone.picking().isPresent()) {
            return pickRefCommand(clone, clone.picking().get(), command);
        }
        Optional<Effect> searched = searchCommand(clone, command);
        if (searched.isPresent()) {
            return searched.get();
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case NEXT_TAB, PREVIOUS_TAB -> {
                if (clone.back().isPresent()) {
                    yield backTo(clone.back()
                            .map(history -> history.withGraphShown(graphShown))
                            .map(RepoPopup.class::cast));
                }
                yield RepoPlan.defaultBranch(state.open())
                        .map(this::openHistory)
                        .orElse(Effect.NONE);
            }
            case BRANCHES -> clone.refs().isEmpty() ? Effect.NONE : setRepoPopup(clone.pickerFiltered(""));
            case COPILOT -> {
                graphShown = !clone.graphShown();
                yield setRepoPopup(clone.withGraphShown(graphShown));
            }
            case MOVE_UP -> moveCommits(clone, -1);
            case MOVE_DOWN -> moveCommits(clone, 1);
            case PAGE_UP -> moveCommits(clone, -DEFAULT_PAGE_ROWS);
            case PAGE_DOWN -> moveCommits(clone, DEFAULT_PAGE_ROWS);
            case HOME -> moveCommits(clone, -FAR);
            case END -> moveCommits(clone, FAR);
            case COPY_SHA -> copySha(clone.shown().chosen());
            case OPEN -> {
                Optional<Commit> commit = clone.shown().chosen();
                if (commit.isEmpty()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                setRepoPopup(clone.with(commits.withDiff(Optional.of(PullPopup.Diff.loading(id, commit.get())))));
                yield new Effect.LoadLocalCommitDiff(
                        id, state.open().path().orElseThrow(), commit.get().sha());
            }
            case OPEN_BROWSER ->
                clone.shown()
                        .chosen()
                        .map(commit -> browse(repoUrl + "/commit/" + commit.sha()))
                        .orElse(Effect.NONE);
            case CLOSE_OVERLAY -> setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /** The branch or tag picker over the clone's commits: typing filters, Enter lists the one under the cursor alone. */
    private Effect pickRefCommand(RepoPopup.CloneGraph clone, RepoPopup.RefPicker picker, Command command) {
        int page = Math.max(1, AppView.readerRows(height) - 2);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(clone.pickerMoved(-1));
            case MOVE_DOWN -> setRepoPopup(clone.pickerMoved(1));
            case PAGE_UP -> setRepoPopup(clone.pickerMoved(-page));
            case PAGE_DOWN -> setRepoPopup(clone.pickerMoved(page));
            case HOME -> setRepoPopup(clone.pickerMoved(-FAR));
            case END -> setRepoPopup(clone.pickerMoved(FAR));
            case BACKSPACE ->
                picker.filter().isEmpty()
                        ? Effect.NONE
                        : setRepoPopup(clone.pickerFiltered(erasedFrom(picker.filter())));
            case CLOSE_OVERLAY ->
                setRepoPopup(picker.filter().isEmpty() ? clone.picking(Optional.empty()) : clone.pickerFiltered(""));
            case OPEN -> {
                List<Optional<GitLog.Ref>> choices = clone.choices();
                if (choices.isEmpty()) {
                    yield Effect.NONE;
                }
                Optional<GitLog.Ref> chosen = choices.get(clone.pickerCursor());
                yield chosen.equals(clone.only())
                        ? setRepoPopup(clone.picking(Optional.empty()))
                        : openCloneGraph(chosen, clone.back());
            }
            default -> Effect.NONE;
        };
    }

    /** A page of the clone's commits, for the graph that asked for it: its first page or the next one. */
    public void onCloneGraph(long requestId, GitLog page) {
        updateRepoPopup(requestId, RepoPopup.CloneGraph.class, clone -> clone.withPage(page));
    }

    public void onCloneGraphFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.CloneGraph.class, clone -> clone.withFailure(message));
    }

    /**
     * The key b on the overview of a repository that is not cloned, or in the commit history: the branches on GitHub,
     * to choose the one whose files the overview shows, or whose commits the history lists.
     */
    private Effect openGitHubBranches(Optional<RepoPopup.History> back) {
        OpenRepo open = state.open();
        Optional<String> branch = RepoPlan.defaultBranch(open);
        if (branch.isEmpty()) {
            setOpen(open.withNote(Optional.of(Note.refused("GitHub has not named the default branch yet"))));
            return Effect.NONE;
        }
        long id = nextId();
        setOpen(open.withNote(Optional.empty()));
        setRepoPopup(
                back.isEmpty() && open.path().isEmpty()
                        ? RepoPopup.GitHubBranches.forOverview(
                                id, branch.get(), shownBranch().orElse(branch.get()))
                        : RepoPopup.GitHubBranches.loading(id, branch.get(), back));
        return new Effect.LoadGitHubBranches(id, open.repo(), branch.get());
    }

    /**
     * The branches on GitHub: typing filters, Enter lists the commits of the branch under the cursor (or, opened from the
     * overview, shows its files there), Esc clears the filter, then goes back to the history it was opened from, or
     * closes.
     */
    private Effect gitHubBranchesCommand(RepoPopup.GitHubBranches branches, Command command) {
        int page = Math.max(1, AppView.readerRows(height) - 2);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(branches.moved(-1));
            case MOVE_DOWN -> setRepoPopup(branches.moved(1));
            case PAGE_UP -> setRepoPopup(branches.moved(-page));
            case PAGE_DOWN -> setRepoPopup(branches.moved(page));
            case HOME -> setRepoPopup(branches.moved(-FAR));
            case END -> setRepoPopup(branches.moved(FAR));
            case BACKSPACE ->
                branches.filter().isEmpty()
                        ? Effect.NONE
                        : setRepoPopup(branches.withFilter(erasedFrom(branches.filter())));
            case CLOSE_OVERLAY ->
                !branches.filter().isEmpty()
                        ? setRepoPopup(branches.withFilter(""))
                        : branches.pullPick().isPresent()
                                ? backTo(branches.pullPick().get().previous().map(RepoPopup.class::cast))
                                : backTo(branches.comparing()
                                        .flatMap(RepoPopup.Comparing::compare)
                                        .<RepoPopup>map(RepoPopup.class::cast)
                                        .or(() -> branches.back().map(RepoPopup.class::cast)));
            case OPEN -> {
                Optional<String> chosen = branches.chosen();
                if (chosen.isEmpty()) {
                    yield Effect.NONE;
                }
                if (branches.pullPick().isPresent()) {
                    Optional<String> head = branches.pullPick().get().head();
                    if (head.isEmpty()) {
                        yield setRepoPopup(branches.pickingPullBranch(Optional.of(branches)));
                    }
                    long id = nextId();
                    RepoRef repo = state.open().repo();
                    setRepoPopup(RepoPopup.NewPull.loading(id, repo, head.get()));
                    yield new Effect.LoadRemotePullForm(id, repo, head.get(), chosen.get());
                }
                if (branches.comparing().isPresent()) {
                    RepoPopup.Comparing comparing = branches.comparing().get();
                    // The comparison already has that ref on the side picked: it comes back as it was
                    if (chosen.equals(comparing.current())) {
                        yield backTo(comparing.compare().map(RepoPopup.class::cast));
                    }
                    Optional<RepoPopup.History> history = branches.back();
                    yield comparing.base()
                            ? openCompare(chosen.get(), comparing.other(), history)
                            : openCompare(comparing.other(), chosen.get(), history);
                }
                // The history, or the overview, already shows that branch: it comes back as it was, the cursor where it
                // was
                if (chosen.equals(branches.current())) {
                    yield backTo(branches.back().map(RepoPopup.class::cast));
                }
                if (branches.overview().isPresent()) {
                    setRepoPopup(Optional.empty());
                    yield loadRemoteFiles(chosen.filter(name -> !name.equals(branches.defaultBranch())));
                }
                yield openHistory(chosen.get());
            }
            default -> Effect.NONE;
        };
    }

    /** The branches on GitHub, for the picker that asked for them. */
    public void onGitHubBranches(long requestId, BranchClient.BranchPage page) {
        updateRepoPopup(requestId, RepoPopup.GitHubBranches.class, branches -> branches.withPage(page));
        updateBase(requestId, base -> base.withPage(page));
    }

    public void onGitHubBranchesFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.GitHubBranches.class, branches -> branches.withFailure(message));
        updateBase(requestId, base -> base.withFailure(message));
    }

    /** The base popup of the pull request on screen, changed when it is the one that read {@code requestId}. */
    private void updateBase(long requestId, UnaryOperator<PullPopup.Base> change) {
        updatePullPopup(popup ->
                popup instanceof PullPopup.Base base && base.requestId() == requestId ? change.apply(base) : popup);
        if (state.issueOpen()
                && state.open().work().issue().flatMap(IssueScreen::popup).orElse(null)
                        instanceof PullPopup.LinkBranch branch) {
            branch.picking()
                    .filter(base -> base.requestId() == requestId)
                    .ifPresent(base -> updateIssue(issue ->
                            issue.withPopup(Optional.of(branch.withPicking(Optional.of(change.apply(base)))))));
        }
    }

    // Comparing two refs

    /**
     * c in the history, or c or b in a comparison: the branches and the tags on GitHub, to pick one side of a
     * comparison. Both are read at once, under one request id.
     */
    private Effect pickCompareSide(Optional<RepoPopup.History> history, RepoPopup.Comparing comparing) {
        OpenRepo open = state.open();
        Optional<String> branch = RepoPlan.defaultBranch(open);
        if (branch.isEmpty()) {
            setOpen(open.withNote(Optional.of(Note.refused("GitHub has not named the default branch yet"))));
            return Effect.NONE;
        }
        long id = nextId();
        setOpen(open.withNote(Optional.empty()));
        setRepoPopup(RepoPopup.GitHubBranches.comparing(id, branch.get(), history, comparing));
        return new Effect.Batch(List.of(
                new Effect.LoadGitHubBranches(id, open.repo(), branch.get()),
                new Effect.LoadTags(id, open.repo(), Optional.empty())));
    }

    /** Compares {@code base...head} on GitHub; Esc goes back to {@code history}. */
    private Effect openCompare(String base, String head, Optional<RepoPopup.History> history) {
        long id = nextId();
        setRepoPopup(RepoPopup.Compare.loading(id, nextId(), base, head, history));
        return new Effect.LoadCompare(id, state.open().repo(), base, head);
    }

    /**
     * A comparison: Enter opens the diff of the commit under the cursor, v the diff of the whole comparison, Esc closes
     * the diff, then goes back to the history. c picks the base again, b the head, s swaps them. A move onto the last
     * commit read asks for older ones.
     */
    private Effect compareCommand(RepoPopup.Compare compare, Command command) {
        PullPopup.Commits commits = compare.commits();
        String repoUrl = "https://github.com/" + state.open().repo().fullName();
        String compareUrl = repoUrl + "/compare/" + compare.base() + "..." + compare.head();
        if (commits.diff().isPresent()) {
            PullPopup.Diff shown = commits.diff().get();
            return switch (command) {
                case NEXT_TAB, PREVIOUS_TAB -> Effect.NONE;
                case OPEN_BROWSER ->
                    browse(atLines(
                            shown.commit()
                                    .map(commit -> repoUrl + "/commit/" + commit.sha())
                                    .orElse(compareUrl),
                            shown,
                            true));
                default ->
                    diffCommand(
                            shown,
                            command,
                            true,
                            diff -> setRepoPopup(compare.with(commits.withDiff(Optional.of(diff)))),
                            () -> setRepoPopup(compare.with(commits.withDiff(Optional.empty()))));
            };
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case CHANGE_SCOPE ->
                pickCompareSide(compare.back(), new RepoPopup.Comparing(true, compare.head(), Optional.of(compare)));
            case BRANCHES ->
                pickCompareSide(compare.back(), new RepoPopup.Comparing(false, compare.base(), Optional.of(compare)));
            case SYNC_FORK -> openCompare(compare.head(), compare.base(), compare.back());
            case MOVE_UP -> moveCompare(compare, -1);
            case MOVE_DOWN -> moveCompare(compare, 1);
            case PAGE_UP -> moveCompare(compare, -DEFAULT_PAGE_ROWS);
            case PAGE_DOWN -> moveCompare(compare, DEFAULT_PAGE_ROWS);
            case HOME -> moveCompare(compare, -FAR);
            case END -> moveCompare(compare, FAR);
            case COPY_SHA -> copySha(commits.chosen());
            case OPEN ->
                commits.chosen()
                        .map(commit -> commitDiff(
                                commit, diff -> setRepoPopup(compare.with(commits.withDiff(Optional.of(diff))))))
                        .orElse(Effect.NONE);
            // The files came with the comparison: the diff of the whole of it needs no read
            case VIEW_DIFF ->
                compare.comparison()
                        .map(comparison -> setRepoPopup(compare.with(commits.withDiff(Optional.of(
                                PullPopup.Diff.loading(compare.requestId()).withFiles(comparison.files()))))))
                        .orElse(Effect.NONE);
            case OPEN_BROWSER ->
                browse(commits.chosen()
                        .map(commit -> repoUrl + "/commit/" + commit.sha())
                        .orElse(compareUrl));
            case CLOSE_OVERLAY -> backTo(compare.back().map(RepoPopup.class::cast));
            default -> Effect.NONE;
        };
    }

    private Effect moveCompare(RepoPopup.Compare compare, int delta) {
        RepoPopup.Compare moved = compare.with(compare.commits().moved(delta));
        if (!moved.wantsMore()) {
            return setRepoPopup(moved);
        }
        return readOlder(moved);
    }

    private Effect readOlder(RepoPopup.Compare compare) {
        long id = nextId();
        setRepoPopup(compare.reading(id));
        Comparison comparison = compare.comparison().orElseThrow();
        return new Effect.LoadCompareCommits(
                id,
                state.open().repo(),
                comparison.baseSha(),
                comparison.headSha().orElseThrow(),
                compare.olderPage());
    }

    /** GitHub's comparison, for the popup that asked for it. */
    public Effect onComparison(long requestId, Comparison comparison) {
        updateRepoPopup(requestId, RepoPopup.Compare.class, compare -> compare.withComparison(comparison));
        return shownCompare()
                .filter(compare -> compare.requestId() == requestId)
                .map(compare -> checkRollups(compare.commits(), comparison.commits()))
                .orElse(Effect.NONE);
    }

    private Optional<RepoPopup.Compare> shownCompare() {
        return state.open() != null && state.open().work().popup().orElse(null) instanceof RepoPopup.Compare compare
                ? Optional.of(compare)
                : Optional.empty();
    }

    public void onComparisonFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.Compare.class, compare -> compare.withFailure(message));
    }

    /** Older commits of the comparison, oldest first, for the read the cursor asked. */
    public Effect onCompareCommits(long requestId, List<Commit> page) {
        int before = shownCompare().map(compare -> compare.read().size()).orElse(0);
        return updateCompareRead(requestId, compare -> compare.withOlder(page))
                .map(compare -> appendedChecks(compare.commits(), before))
                .orElse(Effect.NONE);
    }

    public void onCompareCommitsFailure(long requestId, String message) {
        updateCompareRead(requestId, compare -> compare.withFailure(message));
    }

    private Optional<RepoPopup.Compare> updateCompareRead(long requestId, UnaryOperator<RepoPopup.Compare> change) {
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.Compare compare
                && compare.reading().equals(Optional.of(requestId))) {
            RepoPopup.Compare changed = change.apply(compare);
            setRepoPopup(changed);
            return Optional.of(changed);
        }
        return Optional.empty();
    }

    // Tags

    /**
     * T on the overview, or in the commit history: the tags of the clone, or of GitHub for a repository that is not
     * cloned. From the history, a new tag goes on the commit under the cursor.
     */
    private Effect openTags(Optional<Commit> target, Optional<RepoPopup.History> back) {
        OpenRepo open = state.open();
        long id = nextId();
        setOpen(open.withProposed(Optional.empty()).withNote(Optional.empty()));
        setRepoPopup(RepoPopup.Tags.loading(id, open.path().isPresent(), target, back));
        return new Effect.LoadTags(id, open.repo(), open.path());
    }

    /**
     * The tags: typing filters, Enter on a typed name no tag has opens the new tag form, Enter on a tag the remote lacks
     * proposes its push and Enter again in the confirmation pushes it. Esc clears the filter, then goes back to the
     * history it was opened from, or closes.
     */
    private Effect tagsCommand(RepoPopup.Tags tags, Command command) {
        if (tags.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (tags.pushing().isPresent()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> startTagPush(tags, tags.pushing().get());
                case CLOSE_OVERLAY -> setRepoPopup(tags.proposing(Optional.empty()));
                default -> Effect.NONE;
            };
        }
        if (tags.deletion().isPresent()) {
            return tagDeletionCommand(tags, tags.deletion().get(), command);
        }
        int page = Math.max(1, AppView.readerRows(height) - 2);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(tags.moved(-1));
            case MOVE_DOWN -> setRepoPopup(tags.moved(1));
            case PAGE_UP -> setRepoPopup(tags.moved(-page));
            case PAGE_DOWN -> setRepoPopup(tags.moved(page));
            case HOME -> setRepoPopup(tags.moved(-FAR));
            case END -> setRepoPopup(tags.moved(FAR));
            case BACKSPACE ->
                tags.filter().isEmpty() ? Effect.NONE : setRepoPopup(tags.withFilter(erasedFrom(tags.filter())));
            case CLOSE_OVERLAY ->
                !tags.filter().isEmpty()
                        ? setRepoPopup(tags.withFilter(""))
                        : backTo(tags.back().map(RepoPopup.class::cast));
            case OPEN -> {
                if (tags.onNew()) {
                    yield setRepoPopup(RepoPopup.NewTag.of(tags, tags.newName().orElseThrow()));
                }
                Optional<Tag> chosen = tags.selected().filter(_ -> tags.local());
                if (chosen.isEmpty()) {
                    yield Effect.NONE;
                }
                List<Remote> remotes =
                        state.open().git().map(GitStatus::remotes).orElse(List.of());
                if (remotes.size() > 1) {
                    yield setRepoPopup(RepoPopup.PushTarget.of(
                            remotes, blockedRemotes(), tags.remote(), chosen, Optional.of(tags)));
                }
                if (blockedRemotes().contains(tags.remote())) {
                    yield setRepoPopup(tags.withNote(Note.refused(RepoPlan.blockedWords(tags.remote()))));
                }
                Optional<String> refusal = RepoPlan.tagPushRefusal(chosen.get(), tags.remote());
                yield refusal.isPresent()
                        ? setRepoPopup(tags.withNote(Note.info(refusal.get())))
                        : setRepoPopup(tags.proposing(chosen));
            }
            case DELETE -> offerTagDeletion(tags);
            default -> Effect.NONE;
        };
    }

    /**
     * Delete in the tags of a clone: the ways to delete the marked tags, or the one under the cursor. When the remote has
     * any of them, GitHub is asked first which ones a release uses.
     */
    private Effect offerTagDeletion(RepoPopup.Tags tags) {
        List<Tag> targets = tags.targets();
        if (!tags.local() || tags.tags().isEmpty() || targets.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        RepoPopup.Tags.Deletion deletion = RepoPopup.Tags.Deletion.of(id, targets, tags.remote());
        setRepoPopup(tags.withDeletion(Optional.of(deletion)));
        if (deletion.checked()) {
            return Effect.NONE;
        }
        return new Effect.FindTagReleases(
                id,
                state.open().repo(),
                RepoPopup.Tags.Deletion.onRemote(targets).stream()
                        .map(Tag::name)
                        .toList());
    }

    /**
     * The ways to delete tags: the arrows choose, Enter proposes the one under the cursor and Enter again in the
     * confirmation deletes. Esc goes back one step: from the confirmation to the ways, then to the tags.
     */
    private Effect tagDeletionCommand(RepoPopup.Tags tags, RepoPopup.Tags.Deletion deletion, Command command) {
        if (deletion.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> startTagDeletion(tags, deletion);
                case CLOSE_OVERLAY -> setRepoPopup(tags.withDeletion(Optional.of(deletion.withProposed(false))));
                default -> Effect.NONE;
            };
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(tags.withDeletion(Optional.of(deletion.moved(-1))));
            case MOVE_DOWN -> setRepoPopup(tags.withDeletion(Optional.of(deletion.moved(1))));
            case HOME -> setRepoPopup(tags.withDeletion(Optional.of(deletion.moved(-FAR))));
            case END -> setRepoPopup(tags.withDeletion(Optional.of(deletion.moved(FAR))));
            case CLOSE_OVERLAY -> setRepoPopup(tags.withDeletion(Optional.empty()));
            case OPEN ->
                deletion.selected().isPresent()
                        ? setRepoPopup(tags.withDeletion(Optional.of(deletion.withProposed(true))))
                        : Effect.NONE;
            default -> Effect.NONE;
        };
    }

    /** Enter in the deletion's confirmation: the only place a tag is deleted. */
    private Effect startTagDeletion(RepoPopup.Tags tags, RepoPopup.Tags.Deletion deletion) {
        Optional<Path> checkout = state.open().path();
        Optional<RepoPopup.Tags.Choice> choice = deletion.selected();
        if (checkout.isEmpty() || choice.isEmpty()) {
            return setRepoPopup(tags.withDeletion(Optional.of(deletion.withProposed(false))));
        }
        long id = nextId();
        setRepoPopup(tags.started(id));
        return new Effect.DeleteTags(id, checkout.get(), choice.get().deletions());
    }

    /** Enter in the push's confirmation: the only place a tag is pushed. */
    private Effect startTagPush(RepoPopup.Tags tags, Tag tag) {
        Optional<Path> checkout = state.open().path();
        if (checkout.isEmpty()) {
            return setRepoPopup(tags.proposing(Optional.empty()));
        }
        long id = nextId();
        setRepoPopup(tags.started(id));
        return new Effect.PushTag(id, checkout.get(), tags.remote(), tag.name());
    }

    /**
     * The new tag form: Tab moves between the subject and the details of its message, Ctrl+S proposes the tag, Enter in
     * the confirmation creates it. Esc with edits asks first, then goes back to the tags.
     */
    private Effect newTagCommand(RepoPopup.NewTag tag, Command command) {
        if (tag.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (tag.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> startTag(tag);
                case CLOSE_OVERLAY -> setRepoPopup(tag.withProposed(false));
                default -> Effect.NONE;
            };
        }
        RepoPopup.Message message = tag.message();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case SAVE -> tag.onGitHub() ? checkGitHubTag(tag) : setRepoPopup(tag.withProposed(true));
            case CLOSE_OVERLAY -> {
                if (message.changed() && !message.discarding()) {
                    yield setRepoPopup(tag.withMessage(message.askingToDiscard()));
                }
                yield setRepoPopup(tag.back());
            }
            case NEXT_TAB, PREVIOUS_TAB ->
                setRepoPopup(tag.focused(
                        tag.focus() == RepoPopup.Field.TITLE ? RepoPopup.Field.BODY : RepoPopup.Field.TITLE));
            default -> {
                if (tag.focus() == RepoPopup.Field.TITLE && (command == Command.OPEN || command == Command.MOVE_DOWN)) {
                    yield setRepoPopup(tag.focused(RepoPopup.Field.BODY));
                }
                if (tag.focus() == RepoPopup.Field.BODY && command == Command.MOVE_UP && atTop(message.body())) {
                    yield setRepoPopup(tag.focused(RepoPopup.Field.TITLE));
                }
                yield editMessage(message, tag.focus(), command)
                        .map(edited -> setRepoPopup(tag.withMessage(edited)))
                        .orElse(Effect.NONE);
            }
        };
    }

    /**
     * Ctrl+S in the form of a tag on GitHub: GitHub is asked whether the name is free, since only its newest tags were
     * read, and which commit the tag goes on, so the confirmation names it.
     */
    private Effect checkGitHubTag(RepoPopup.NewTag tag) {
        Optional<String> branch = RepoPlan.defaultBranch(state.open());
        if (tag.target().isEmpty() && branch.isEmpty()) {
            return setRepoPopup(tag.withNote("GitHub has not named the default branch yet"));
        }
        long id = nextId();
        setRepoPopup(tag.checking(id));
        return new Effect.CheckGitHubTag(id, state.open().repo(), tag.name(), tag.target(), branch.orElse(""));
    }

    /** No tag on GitHub has the name: the tag is proposed on the commit GitHub named. */
    public void onGitHubTagFree(long requestId, Commit commit) {
        checkingTag(requestId).ifPresent(tag -> setRepoPopup(tag.checked(commit)));
    }

    /** GitHub has a tag of that name, beyond the ones listed: the form stays, saying so. */
    public void onGitHubTagTaken(long requestId) {
        checkingTag(requestId)
                .ifPresent(tag ->
                        setRepoPopup(tag.withNote(tag.name() + " is already a tag on GitHub: choose another name")));
    }

    private Optional<RepoPopup.NewTag> checkingTag(long requestId) {
        return state.open() != null
                        && state.open().work().popup().orElse(null) instanceof RepoPopup.NewTag tag
                        && tag.checking()
                        && tag.running().filter(id -> id == requestId).isPresent()
                ? Optional.of(tag)
                : Optional.empty();
    }

    /** Enter in the new tag's confirmation: the only place a tag is made. */
    private Effect startTag(RepoPopup.NewTag tag) {
        if (tag.onGitHub()) {
            if (tag.commit().isEmpty()) {
                return setRepoPopup(tag.withProposed(false));
            }
            long id = nextId();
            setRepoPopup(tag.started(id));
            return new Effect.CreateGitHubTag(
                    id, state.open().repo(), tag.name(), tag.commit().get().sha(), tag.annotation());
        }
        Optional<Path> checkout = state.open().path();
        if (checkout.isEmpty()) {
            return setRepoPopup(tag.withNote("The tag needs a clone"));
        }
        long id = nextId();
        setRepoPopup(tag.started(id));
        return new Effect.CreateTag(id, checkout.get(), tag.name(), tag.target().map(Commit::sha), tag.annotation());
    }

    public void onLocalTags(long requestId, Tag.Local local) {
        updateRepoPopup(requestId, RepoPopup.Tags.class, tags -> tags.withLocal(local));
    }

    /** GitHub's tags, for the tags popup, or for the picker of a side of a comparison, that asked for them. */
    public void onGitHubTags(long requestId, Tag.Page page) {
        updateRepoPopup(requestId, RepoPopup.Tags.class, tags -> tags.withPage(page));
        updateRepoPopup(requestId, RepoPopup.GitHubBranches.class, branches -> branches.withTags(page));
    }

    public void onTagsFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.Tags.class, tags -> tags.withFailure("Cannot list the tags: " + message));
        updateRepoPopup(
                requestId,
                RepoPopup.GitHubBranches.class,
                branches -> branches.withTagsFailure("Cannot list the tags: " + message));
    }

    /** git or GitHub made the tag: the tags come back, read again, with the cursor on the new one. */
    public Effect onTagCreated(long requestId, String text) {
        OpenRepo open = state.open();
        if (open == null
                || !(open.work().popup().orElse(null) instanceof RepoPopup.NewTag tag)
                || tag.running().filter(id -> id == requestId).isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setRepoPopup(tag.back().reading(id, tag.name(), new Note(true, text)));
        return new Effect.LoadTags(id, open.repo(), open.path());
    }

    /** git or GitHub refused the tag, or its check: the form stays, with the reason, so nothing typed is lost. */
    public void onTagRefused(long requestId, String message) {
        OpenRepo open = state.open();
        if (open != null
                && open.work().popup().orElse(null) instanceof RepoPopup.NewTag tag
                && tag.running().filter(id -> id == requestId).isPresent()) {
            setRepoPopup(tag.withNote(message));
        }
    }

    /** The remote has the tag: the tags are read again, so it shows as pushed, the cursor staying on it. */
    public Effect onTagPushed(long requestId, String name, String text) {
        Optional<RepoPopup.Tags> tags = runningTagWrite(requestId);
        if (tags.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setRepoPopup(tags.get().reading(id, name, new Note(true, text)));
        return Effect.all(
                new Effect.LoadTags(id, state.open().repo(), state.open().path()), runsAfterPush());
    }

    /** git refused the push: the tags stay as they are, with git's reason. */
    public void onTagPushRefused(long requestId, String message) {
        runningTagWrite(requestId)
                .ifPresent(tags -> setRepoPopup(tags.withNote(Note.refused("Not pushed: " + message))));
    }

    /** GitHub said which of the tags a release uses: the ways through the remote may now be proposed. */
    public void onTagReleases(long requestId, List<String> released) {
        updateTagDeletion(requestId, deletion -> deletion.withReleased(released));
    }

    /** GitHub could not say: a deletion on the remote may still be proposed, and the confirmation says it is unchecked. */
    public void onTagReleasesUnknown(long requestId, String message) {
        updateTagDeletion(requestId, deletion -> deletion.withUnchecked(message));
    }

    private void updateTagDeletion(long requestId, UnaryOperator<RepoPopup.Tags.Deletion> change) {
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.Tags tags
                && tags.running().isEmpty()
                && tags.deletion()
                        .filter(deletion -> deletion.requestId() == requestId)
                        .isPresent()) {
            setRepoPopup(
                    tags.withDeletion(Optional.of(change.apply(tags.deletion().get()))));
        }
    }

    /** git deleted the tags: they are read again, the cursor on the tag that took their place. */
    public Effect onTagsDeleted(long requestId, String text) {
        return afterTagDeletion(requestId, new Note(true, text), true);
    }

    /**
     * git refused one tag or more: the others are deleted all the same, so the tags are read again, with git's reason.
     * The cursor stays on its tag, which may be one kept.
     */
    public Effect onTagDeletionRefused(long requestId, String message) {
        return afterTagDeletion(requestId, Note.refused("Not deleted: " + message), false);
    }

    private Effect afterTagDeletion(long requestId, Note said, boolean deleted) {
        Optional<RepoPopup.Tags> running = runningTagWrite(requestId);
        if (running.isEmpty() || running.get().deletion().isEmpty()) {
            return Effect.NONE;
        }
        RepoPopup.Tags tags = running.get();
        Optional<String> focus = deleted
                ? tags.after(
                        tags.deletion().get().tags().stream().map(Tag::name).toList())
                : tags.selected().map(Tag::name);
        long id = nextId();
        setRepoPopup(tags.reading(id, focus, said));
        // GitHub turns the release of a deleted tag into a draft
        return Effect.all(
                new Effect.LoadTags(id, state.open().repo(), state.open().path()),
                state.open().work().releases().asked() ? loadReleases() : Effect.NONE);
    }

    private Optional<RepoPopup.Tags> runningTagWrite(long requestId) {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.Tags.class::isInstance)
                .map(RepoPopup.Tags.class::cast)
                .filter(tags -> tags.running().filter(id -> id == requestId).isPresent());
    }

    // Topics

    /** L on the overview: the repository's topics, read again from GitHub. */
    private Effect openTopics() {
        OpenRepo open = state.open();
        long id = nextId();
        setOpen(open.withProposed(Optional.empty()).withNote(Optional.empty()));
        setRepoPopup(RepoPopup.Topics.loading(id));
        return new Effect.LoadTopics(id, open.repo());
    }

    /**
     * The topics: typing filters, Enter on a typed name the repository lacks proposes adding it, Delete proposes removing
     * the topic under the cursor, and Enter in the confirmation sends the change. Esc clears the filter, then closes.
     */
    private Effect topicsCommand(RepoPopup.Topics topics, Command command) {
        if (topics.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (topics.proposed().isPresent()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> startTopicChange(topics, topics.proposed().get());
                case CLOSE_OVERLAY -> setRepoPopup(topics.proposing(Optional.empty()));
                default -> Effect.NONE;
            };
        }
        int page = Math.max(1, AppView.readerRows(height) - 2);
        String filter = topics.filter();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(topics.moved(-1));
            case MOVE_DOWN -> setRepoPopup(topics.moved(1));
            case PAGE_UP -> setRepoPopup(topics.moved(-page));
            case PAGE_DOWN -> setRepoPopup(topics.moved(page));
            case HOME -> setRepoPopup(topics.moved(-FAR));
            case END -> setRepoPopup(topics.moved(FAR));
            case BACKSPACE -> filter.isEmpty() ? Effect.NONE : setRepoPopup(topics.withFilter(erasedFrom(filter)));
            case CLOSE_OVERLAY ->
                filter.isEmpty() ? setRepoPopup(Optional.empty()) : setRepoPopup(topics.withFilter(""));
            case OPEN ->
                topics.onNew()
                        ? setRepoPopup(topics.proposing(Optional.of(
                                new RepoPopup.Topics.Change(topics.newName().orElseThrow(), true))))
                        : Effect.NONE;
            case DELETE ->
                topics.selected()
                        .map(topic ->
                                setRepoPopup(topics.proposing(Optional.of(new RepoPopup.Topics.Change(topic, false)))))
                        .orElse(Effect.NONE);
            default -> Effect.NONE;
        };
    }

    /** Enter in the confirmation of a topic change: the only place a repository's topics change. */
    private Effect startTopicChange(RepoPopup.Topics topics, RepoPopup.Topics.Change change) {
        long id = nextId();
        setRepoPopup(topics.started(id));
        return new Effect.ChangeTopic(id, state.open().repo(), change.topic(), change.add());
    }

    public void onTopics(long requestId, List<String> topics) {
        updateRepoPopup(requestId, RepoPopup.Topics.class, popup -> popup.withTopics(topics));
    }

    public void onTopicsFailure(long requestId, String message) {
        updateRepoPopup(
                requestId, RepoPopup.Topics.class, popup -> popup.withFailure("Cannot read the topics: " + message));
    }

    /** GitHub has the change: the popup and the overview both show the topics it now has. */
    public void onTopicChanged(long requestId, List<String> topics, String message) {
        runningTopicChange(requestId).ifPresent(popup -> {
            setRepoPopup(popup.changed(topics, popup.proposed().orElseThrow(), message));
            if (state.open().info().orElse(null) instanceof RepoInfo.Details details) {
                setOpen(state.open().withInfo(details.withTopics(topics)));
            }
        });
    }

    /** GitHub refused the change: the topics stay as they were, with its reason. */
    public void onTopicRefused(long requestId, String message) {
        runningTopicChange(requestId).ifPresent(popup -> setRepoPopup(popup.refused("Not changed: " + message)));
    }

    private Optional<RepoPopup.Topics> runningTopicChange(long requestId) {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.Topics.class::isInstance)
                .map(RepoPopup.Topics.class::cast)
                .filter(topics -> topics.running().filter(id -> id == requestId).isPresent());
    }

    // Settings

    /** The comma on the overview: the repository's settings, read again from GitHub. */
    private Effect openSettings() {
        long id = nextId();
        setRepoPopup(RepoPopup.Settings.loading(id));
        return new Effect.LoadSettings(id, state.open().repo());
    }

    /**
     * The settings: space changes the one under the cursor, e edits the description, Enter reviews the changes, and
     * Enter in the confirmation sends them. Esc asks once before it drops changes not sent.
     */
    private Effect settingsCommand(RepoPopup.Settings settings, Command command) {
        if (settings.editing().isPresent()) {
            return settingsDescriptionCommand(settings, settings.editing().get(), command);
        }
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (settings.running().isPresent()) {
            return Effect.NONE;
        }
        if (settings.proposed()) {
            return switch (command) {
                case OPEN -> startSettingsChange(settings);
                case CLOSE_OVERLAY -> setRepoPopup(settings.proposing(false));
                default -> Effect.NONE;
            };
        }
        return switch (command) {
            case MOVE_UP -> setRepoPopup(settings.moved(-1));
            case MOVE_DOWN -> setRepoPopup(settings.moved(1));
            case HOME, PAGE_UP -> setRepoPopup(settings.moved(-FAR));
            case END, PAGE_DOWN -> setRepoPopup(settings.moved(FAR));
            case MARK -> settings.editable() ? changeSetting(settings) : Effect.NONE;
            case EDIT_TITLE -> settings.editable() ? editDescription(settings) : Effect.NONE;
            case OPEN -> settings.editable() ? proposeSettings(settings) : Effect.NONE;
            case CLOSE_OVERLAY ->
                settings.changes().isEmpty() || settings.discarding()
                        ? setRepoPopup(Optional.empty())
                        : setRepoPopup(settings.askingToDiscard());
            default -> Effect.NONE;
        };
    }

    private Effect settingsDescriptionCommand(
            RepoPopup.Settings settings, PullPopup.Title description, Command command) {
        return switch (command) {
            case CLOSE_OVERLAY -> setRepoPopup(settings.withEditing(Optional.empty()));
            case OPEN, SAVE -> {
                String text = description.text().strip();
                int over = text.codePointCount(0, text.length()) - RepoSettings.DESCRIPTION_LIMIT;
                yield over > 0
                        ? setRepoPopup(settings.withNote(Note.refused("Too long by " + over + ": GitHub takes "
                                + RepoSettings.DESCRIPTION_LIMIT + " characters")))
                        : setRepoPopup(settings.withDraft(
                                        settings.draft().orElseThrow().withDescription(text))
                                .withEditing(Optional.empty()));
            }
            default ->
                editLine(description, command)
                        .map(edited -> setRepoPopup(settings.withEditing(Optional.of(edited))))
                        .orElse(Effect.NONE);
        };
    }

    private Effect editDescription(RepoPopup.Settings settings) {
        return setRepoPopup(
                settings.withEditing(settings.draft().map(draft -> PullPopup.Title.of(draft.description()))));
    }

    /** Space: switches the setting under the cursor, takes the next commit message, or edits the description. */
    private Effect changeSetting(RepoPopup.Settings settings) {
        RepoSettings draft = settings.draft().orElseThrow();
        return switch (settings.selected().orElseThrow()) {
            case RepoPopup.Settings.Row.Description _ -> editDescription(settings);
            case RepoPopup.Settings.Row.Toggle toggle -> setRepoPopup(settings.withDraft(draft.toggled(toggle.flag())));
            case RepoPopup.Settings.Row.Message message ->
                draft.merge().orElseThrow().allows(message.method())
                        ? setRepoPopup(settings.withDraft(draft.withNextMessage(message.method())))
                        : setRepoPopup(settings.withNote(Note.refused("Allow this merge method first")));
        };
    }

    private Effect proposeSettings(RepoPopup.Settings settings) {
        if (settings.changes().isEmpty()) {
            return setRepoPopup(settings.withNote(Note.info("Nothing changed")));
        }
        boolean mergeable = settings.draft()
                .flatMap(RepoSettings::merge)
                .map(merge -> Arrays.stream(MergeMethod.values()).anyMatch(merge::allows))
                .orElse(true);
        return setRepoPopup(
                mergeable
                        ? settings.proposing(true)
                        : settings.withNote(Note.refused("GitHub needs at least one merge method")));
    }

    /** Enter in the confirmation of the settings: the only place a repository's settings change. */
    private Effect startSettingsChange(RepoPopup.Settings settings) {
        long id = nextId();
        setRepoPopup(settings.started(id));
        return new Effect.ChangeSettings(id, state.open().repo(), settings.changes());
    }

    public void onSettings(long requestId, RepoSettings settings) {
        updateRepoPopup(requestId, RepoPopup.Settings.class, popup -> popup.withSettings(settings));
    }

    public void onSettingsFailure(long requestId, String message) {
        updateRepoPopup(
                requestId,
                RepoPopup.Settings.class,
                popup -> popup.withFailure("Cannot read the settings: " + message));
    }

    /** GitHub has the changes: the popup shows the settings it now has, and the overview the description. */
    public void onSettingsChanged(long requestId, RepoSettings settings) {
        runningSettingsChange(requestId).ifPresent(popup -> {
            setRepoPopup(popup.changed(settings, "Settings changed"));
            if (state.open().info().orElse(null) instanceof RepoInfo.Details details) {
                setOpen(state.open()
                        .withInfo(details.withAbout(Optional.of(settings.description()), details.homepage())));
            }
        });
    }

    public void onSettingsRefused(long requestId, String message) {
        runningSettingsChange(requestId).ifPresent(popup -> setRepoPopup(popup.refused("Not changed: " + message)));
    }

    private Optional<RepoPopup.Settings> runningSettingsChange(long requestId) {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.Settings.class::isInstance)
                .map(RepoPopup.Settings.class::cast)
                .filter(settings ->
                        settings.running().filter(id -> id == requestId).isPresent());
    }

    /** A page of a branch's commits, for the history popup that asked for it: its first page or the next one. */
    public Effect onHistory(long requestId, CommitClient.CommitPage page) {
        int before = shownHistory().map(history -> history.read().size()).orElse(0);
        Optional<RepoPopup.History> shown = updateHistory(requestId, history -> history.withPage(page));
        return Effect.all(
                shown.map(history -> appendedChecks(history.commits(), before)).orElse(Effect.NONE), readTags());
    }

    /** The first page of the tags, asked once the history has commits to name them on. */
    private Effect readTags() {
        List<Effect> effects = new ArrayList<>();
        UnaryOperator<RepoPopup.History> asking = history -> {
            if (history.read().isEmpty()
                    || history.tags().pages() > 0
                    || history.tags().reading().isPresent()
                    || history.pages() != 1) {
                return history;
            }
            long id = nextId();
            effects.add(new Effect.LoadHistoryTags(id, state.open().repo(), Optional.empty()));
            return history.withTags(history.tags().reading(id));
        };
        updateRepoPopup(popup -> switch (popup) {
            case RepoPopup.History history -> asking.apply(history);
            case RepoPopup.CloneGraph clone
            when clone.back().isPresent() -> {
                RepoPopup.History back = clone.back().get();
                RepoPopup.History asked = asking.apply(back);
                yield asked == back ? clone : clone.withBack(asked);
            }
            default -> popup;
        });
        return Effect.all(effects);
    }

    public void onHistoryFailure(long requestId, String message) {
        updateHistory(requestId, history -> history.withFailure(message));
    }

    private Optional<RepoPopup.History> shownHistory() {
        return state.open() != null && state.open().work().popup().orElse(null) instanceof RepoPopup.History history
                ? Optional.of(history)
                : Optional.empty();
    }

    // Overlapping pages may repeat commits whose checks are still in flight.
    private Effect appendedChecks(PullPopup.Commits list, int before) {
        List<Commit> all = list.commits().orElseThrow();
        return checkRollups(list, all.subList(before, all.size()));
    }

    private Optional<RepoPopup.History> updateHistory(long requestId, UnaryOperator<RepoPopup.History> change) {
        // The page of a history left for the clone's commits is kept with it: Tab goes back to it as it is
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.CloneGraph clone
                && clone.back().filter(history -> history.waitsFor(requestId)).isPresent()) {
            setRepoPopup(clone.withBack(change.apply(clone.back().get())));
            return Optional.empty();
        }
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.History history
                && history.waitsFor(requestId)) {
            RepoPopup.History changed = change.apply(history);
            setRepoPopup(changed);
            return Optional.of(changed);
        }
        return Optional.empty();
    }

    // Actions and checks

    /** Whether the actions tab is on screen, with no pull request or issue open over it. */
    private boolean onActions() {
        return state.screen() == Screen.REPOSITORY
                && !state.open().work().detailOpen()
                && state.open().work().section() == Section.ACTIONS;
    }

    private void setActions(ActionsTab actions) {
        setOpen(state.open().withWork(state.open().work().withActions(actions)));
    }

    /** Reads the runs of the actions tab again, of the workflow chosen there. The runs on screen stay meanwhile. */
    private Effect loadRuns() {
        long id = nextId();
        ActionsTab actions = state.open().work().actions();
        setActions(actions.requesting(id).withNotice(Optional.empty()));
        return new Effect.LoadRuns(id, state.open().repo(), actions.workflow().map(Workflow::id));
    }

    /** Reads the runs again once GitHub has had time to start the one just asked for. The notice stays. */
    private Effect runsAfterPush() {
        return state.open().work().actions().asked() ? loadRunsLater() : Effect.NONE;
    }

    private Effect loadRunsLater() {
        long id = nextId();
        ActionsTab actions = state.open().work().actions();
        setActions(actions.requesting(id));
        return new Effect.LoadRuns(id, state.open().repo(), actions.workflow().map(Workflow::id), DISPATCH_DELAY);
    }

    /** Narrows the actions tab to one workflow, or to every workflow again, and reads its runs. */
    private Effect narrowRuns(Optional<Workflow> workflow) {
        long id = nextId();
        setActions(state.open().work().actions().narrowedTo(workflow, id));
        return new Effect.LoadRuns(id, state.open().repo(), workflow.map(Workflow::id));
    }

    /** The key W on a repository tab: the watch popup, with how the user watches the repository read again. */
    private Effect openWatch() {
        long id = nextId();
        setRepoPopup(RepoPopup.Watch.loading(id));
        return new Effect.LoadWatch(id, state.open().repo());
    }

    /**
     * Enter on a state other than the current one proposes it, and Enter again in the confirmation changes it on GitHub:
     * the only place gh-luna changes how a repository is watched. Enter on the current state closes the popup, as
     * GitHub's menu does.
     */
    private Effect watchCommand(RepoPopup.Watch watch, Command command) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (watch.running().isPresent()) {
            return Effect.NONE;
        }
        if (watch.proposed()) {
            return switch (command) {
                case OPEN -> {
                    long id = nextId();
                    setRepoPopup(watch.started(id));
                    yield new Effect.Watch(id, state.open().repo(), watch.chosen());
                }
                case CLOSE_OVERLAY -> setRepoPopup(watch.proposing(false));
                default -> Effect.NONE;
            };
        }
        return switch (command) {
            case MOVE_UP -> setRepoPopup(watch.moved(-1));
            case MOVE_DOWN -> setRepoPopup(watch.moved(1));
            case HOME -> setRepoPopup(watch.moved(-FAR));
            case END -> setRepoPopup(watch.moved(FAR));
            case OPEN -> {
                if (!watch.read()) {
                    yield Effect.NONE;
                }
                // With no state read, every state is a change: none is marked as the current one
                yield watch.current().filter(watch.chosen()::equals).isPresent()
                        ? setRepoPopup(Optional.empty())
                        : setRepoPopup(watch.proposing(true));
            }
            // GitHub's own menu has the custom watch, releases only among them, which its API cannot set
            case OPEN_BROWSER ->
                browse("https://github.com/" + state.open().repo().fullName());
            case CLOSE_OVERLAY -> setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /** The key w on the actions tab: the workflows of the repository, to narrow the runs to one. */
    private Effect openWorkflows() {
        long id = nextId();
        setRepoPopup(RepoPopup.Workflows.loading(id));
        return new Effect.LoadWorkflows(id, state.open().repo());
    }

    /** Enter on a run: the run itself, with its jobs and artifacts read from GitHub each time. */
    private Effect openRun() {
        Optional<WorkflowRun> run = state.open().work().actions().selected();
        if (run.isEmpty()) {
            return Effect.NONE;
        }
        return openRun(run.get());
    }

    private Effect openRun(WorkflowRun run) {
        long id = nextId();
        setRepoPopup(RepoPopup.Run.loading(id, run));
        return new Effect.Batch(List.of(
                new Effect.LoadJobs(id, state.open().repo(), run.id()),
                new Effect.LoadArtifacts(id, state.open().repo(), run.id(), Duration.ZERO)));
    }

    /**
     * The workflow picker. {@code /} types a filter on the name or the file of a workflow; while it is typed the keys
     * are text, and Enter shows the runs of the workflow under the cursor. Esc clears the filter, then closes.
     */
    private Effect workflowsCommand(RepoPopup.Workflows workflows, Command command) {
        String filter = workflows.filter();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(workflows.moved(-1));
            case MOVE_DOWN -> setRepoPopup(workflows.moved(1));
            case PAGE_UP -> setRepoPopup(workflows.moved(-DEFAULT_PAGE_ROWS));
            case PAGE_DOWN -> setRepoPopup(workflows.moved(DEFAULT_PAGE_ROWS));
            case HOME -> setRepoPopup(workflows.moved(-FAR));
            case END -> setRepoPopup(workflows.moved(FAR));
            case START_FILTER -> workflows.workflows().isEmpty() ? Effect.NONE : setRepoPopup(workflows.typing(true));
            case BACKSPACE ->
                filter.isEmpty() ? Effect.NONE : setRepoPopup(workflows.withFilter(erasedFrom(filter), true));
            case CLOSE_OVERLAY -> {
                if (workflows.typing() || !filter.isEmpty()) {
                    yield setRepoPopup(workflows.withFilter("", false));
                }
                yield setRepoPopup(Optional.empty());
            }
            case OPEN -> {
                if (workflows.workflows().isEmpty() || workflows.noMatch()) {
                    yield Effect.NONE;
                }
                setRepoPopup(Optional.empty());
                Optional<Workflow> chosen = workflows.chosen();
                Optional<Long> current =
                        state.open().work().actions().workflow().map(Workflow::id);
                yield chosen.map(Workflow::id).equals(current) ? Effect.NONE : narrowRuns(chosen);
            }
            case OPEN_BROWSER ->
                browse(workflows
                        .chosen()
                        .map(Workflow::url)
                        .orElse("https://github.com/" + state.open().repo().fullName() + "/actions"));
            case DRAFT ->
                workflows
                        .chosen()
                        .map(workflow -> openDispatch(workflow.id(), workflow.name()))
                        .orElse(Effect.NONE);
            default -> Effect.NONE;
        };
    }

    private Effect runCommand(RepoPopup.Run run, Command command) {
        if (run.log().isPresent()) {
            return logCommand(run.log().get(), command, log -> setRepoPopup(run.withLog(log)));
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(run.moved(-1));
            case MOVE_DOWN -> setRepoPopup(run.moved(1));
            case PAGE_UP -> setRepoPopup(run.moved(-DEFAULT_PAGE_ROWS));
            case PAGE_DOWN -> setRepoPopup(run.moved(DEFAULT_PAGE_ROWS));
            case HOME -> setRepoPopup(run.moved(-FAR));
            case END -> setRepoPopup(run.moved(FAR));
            case OPEN ->
                run.selected()
                        .map(job -> {
                            if (!run.stepsShown()) {
                                return setRepoPopup(run.openSteps());
                            }
                            long id = nextId();
                            setRepoPopup(
                                    run.withLog(Optional.of(LogView.loading(id, job.name(), job.url(), run.step()))));
                            // A job that runs has no log yet: its steps are followed until it finishes
                            if (job.outcome() == Check.Outcome.PENDING) {
                                return (Effect)
                                        new Effect.ReadJob(id, state.open().repo(), job.id());
                            }
                            return (Effect)
                                    new Effect.LoadJobLog(id, state.open().repo(), job.id(), job.steps());
                        })
                        .orElse(Effect.NONE);
            case OPEN_BROWSER -> browse(run.url());
            case UNFOLD -> run.stepsShown() ? setRepoPopup(run.unfold()) : Effect.NONE;
            case FOLD -> run.stepsShown() ? setRepoPopup(run.fold()) : Effect.NONE;
            case REPLY -> openRerun(run, false);
            case CLOSE -> proposeCancelRun(run);
            case REFRESH -> {
                long id = nextId();
                setRepoPopup(run.requesting(id));
                RepoRef repo = state.open().repo();
                long runId = run.run().id();
                yield new Effect.Batch(List.of(
                        new Effect.LoadJobs(id, repo, runId),
                        new Effect.LoadRun(id, repo, runId),
                        new Effect.LoadArtifacts(id, repo, runId, Duration.ZERO)));
            }
            case CLOSE_OVERLAY -> setRepoPopup(run.stepsShown() ? Optional.of(run.closeSteps()) : Optional.empty());
            default -> Effect.NONE;
        };
    }

    /**
     * The key R on the actions tab: the choice of what to run again in the run under the cursor, its jobs read for it.
     */
    private Effect openRerun() {
        ActionsTab actions = state.open().work().actions();
        if (actions.filter().typing()) {
            return Effect.NONE;
        }
        Optional<WorkflowRun> run = actions.selected();
        if (run.isEmpty()) {
            return Effect.NONE;
        }
        Optional<String> refusal = rerunRefusal(run.get());
        if (refusal.isPresent()) {
            setActions(actions.withNotice(refusal));
            return Effect.NONE;
        }
        long id = nextId();
        RepoRef repo = state.open().repo();
        openRerun(RepoPopup.Run.loading(id, run.get()), true);
        return new Effect.Batch(List.of(
                new Effect.LoadJobs(id, repo, run.get().id()),
                new Effect.LoadArtifacts(id, repo, run.get().id(), Duration.ZERO)));
    }

    /**
     * The key R in the run popup, or on the actions tab: the choice between the job under the cursor, the failed jobs
     * and every job, once the run has finished.
     */
    private Effect openRerun(RepoPopup.Run run, boolean fromList) {
        Optional<String> refusal = rerunRefusal(run.run());
        if (refusal.isPresent()) {
            return setRepoPopup(run.withFailure(refusal.get()));
        }
        Optional<RunJob> job = fromList || run.artifacts().cursor().isPresent() ? Optional.empty() : run.selected();
        return setRepoPopup(RepoPopup.Rerun.of(run, job, fromList));
    }

    /** Why the run cannot run again: GitHub refuses a run that has not finished, and holds one for approval. */
    private static Optional<String> rerunRefusal(WorkflowRun run) {
        String name = run.workflow() + " #" + run.number();
        if (run.awaitsApproval()) {
            return Optional.of(name + " waits for approval: a on the actions tab approves it");
        }
        if (run.outcome() == Check.Outcome.PENDING) {
            return Optional.of(name + " is still running: it can run again once it has finished");
        }
        return Optional.empty();
    }

    private Effect rerunCommand(RepoPopup.Rerun rerun, Command command) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (rerun.running().isPresent()) {
            return Effect.NONE;
        }
        if (rerun.proposed()) {
            return switch (command) {
                // Enter in the confirmation: the only place the actions tab re-runs a job or a run
                case OPEN -> startRerun(rerun);
                case CLOSE_OVERLAY -> setRepoPopup(rerun.proposing(false));
                default -> Effect.NONE;
            };
        }
        return switch (command) {
            case MOVE_UP -> setRepoPopup(rerun.moved(-1));
            case MOVE_DOWN -> setRepoPopup(rerun.moved(1));
            case HOME -> setRepoPopup(rerun.moved(-FAR));
            case END -> setRepoPopup(rerun.moved(FAR));
            case OPEN -> rerun.chosen().isPresent() ? setRepoPopup(rerun.proposing(true)) : Effect.NONE;
            case OPEN_BROWSER ->
                browse(
                        rerun.chosen().filter(RepoPopup.Rerun.Scope.JOB::equals).isPresent()
                                ? rerun.job().orElseThrow().url()
                                : rerun.back().run().url());
            case CLOSE_OVERLAY -> rerun.fromList() ? setRepoPopup(Optional.empty()) : setRepoPopup(rerun.back());
            default -> Effect.NONE;
        };
    }

    private Effect startRerun(RepoPopup.Rerun rerun) {
        Optional<RepoPopup.Rerun.Scope> chosen = rerun.chosen();
        if (chosen.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setRepoPopup(rerun.started(id));
        RepoRef repo = state.open().repo();
        WorkflowRun run = rerun.back().run();
        return switch (chosen.get()) {
            case JOB -> {
                RunJob job = rerun.job().orElseThrow();
                yield new Effect.RerunJob(id, repo, job.id(), job.name());
            }
            case FAILED -> new Effect.RerunRun(id, repo, run.id(), true, rerunWhat(rerun, chosen.get()));
            case ALL -> new Effect.RerunRun(id, repo, run.id(), false, rerunWhat(rerun, chosen.get()));
        };
    }

    /** The jobs a choice runs again, in words: "the 2 failed jobs of CI #103", "every job of CI #103". */
    static String rerunWhat(RepoPopup.Rerun rerun, RepoPopup.Rerun.Scope scope) {
        WorkflowRun run = rerun.back().run();
        String of = " of " + run.workflow() + " #" + run.number();
        return switch (scope) {
            case JOB -> "the job \u201c" + rerun.job().map(RunJob::name).orElse("") + "\u201d" + of;
            case FAILED -> {
                int count = rerun.failedJobs().size();
                yield count == 1
                        ? "the failed job \u201c"
                                + rerun.failedJobs().getFirst().name() + "\u201d" + of
                        : "the " + count + " failed jobs" + of;
            }
            case ALL -> "every job" + of;
        };
    }

    /**
     * GitHub queued the job or the run again: the run comes back, read again with its jobs to show the new attempt. A
     * re-run from the actions tab shows the run too, and Esc goes back to the tab.
     */
    public Effect onRerun(long requestId, String message) {
        Optional<RepoPopup.Rerun> rerun = runningRerun(requestId);
        if (rerun.isEmpty()) {
            return Effect.NONE;
        }
        RepoPopup.Run back = rerun.get().back();
        WorkflowRun queued = back.run().queuedAgain();
        setActions(state.open().work().actions().withRun(queued).withNotice(Optional.of(message)));
        long id = nextId();
        setRepoPopup(back.withRun(queued).requesting(id));
        RepoRef repo = state.open().repo();
        long runId = back.run().id();
        // Read too early, the jobs and the run would still show the attempt that finished
        return new Effect.Batch(List.of(
                new Effect.LoadJobs(id, repo, runId, DISPATCH_DELAY),
                loadRunsLater(),
                new Effect.LoadArtifacts(id, repo, runId, DISPATCH_DELAY),
                new Effect.LoadRun(id, repo, runId, DISPATCH_DELAY)));
    }

    /** GitHub refused the re-run: the choices stay, with GitHub's reason, until Esc goes back. */
    public void onRerunRefused(long requestId, String message) {
        runningRerun(requestId).ifPresent(rerun -> setRepoPopup(rerun.withFailure("Not started again: " + message)));
    }

    private Optional<RepoPopup.Rerun> runningRerun(long requestId) {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.Rerun.class::isInstance)
                .map(RepoPopup.Rerun.class::cast)
                .filter(rerun -> rerun.running().filter(id -> id == requestId).isPresent());
    }

    /** The key x on the actions tab: proposes to cancel the run under the cursor, while it is queued or runs. */
    private Effect proposeCancelRun() {
        ActionsTab actions = state.open().work().actions();
        if (actions.filter().typing()) {
            return Effect.NONE;
        }
        Optional<WorkflowRun> run = actions.selected();
        if (run.isEmpty()) {
            return Effect.NONE;
        }
        Optional<String> refusal = cancelRefusal(run.get());
        if (refusal.isPresent()) {
            setActions(actions.withNotice(refusal));
            return Effect.NONE;
        }
        return setRepoPopup(RepoPopup.CancelRun.of(Optional.empty(), run.get()));
    }

    /** The key x in the run popup: proposes to cancel the run it shows, while it is queued or runs. */
    private Effect proposeCancelRun(RepoPopup.Run run) {
        Optional<String> refusal = cancelRefusal(run.run());
        if (refusal.isPresent()) {
            return setRepoPopup(run.withFailure(refusal.get()));
        }
        return setRepoPopup(RepoPopup.CancelRun.of(Optional.of(run), run.run()));
    }

    /** Why the run cannot be cancelled: it finished, or GitHub already stops it. */
    private static Optional<String> cancelRefusal(WorkflowRun run) {
        String name = run.workflow() + " #" + run.number();
        if (run.cancelling()) {
            return Optional.of(name + " is already being cancelled");
        }
        if (!run.cancellable()) {
            return Optional.of(
                    name + " has finished (" + run.state() + "): only a queued or running run can be" + " cancelled");
        }
        return Optional.empty();
    }

    private Effect cancelRunCommand(RepoPopup.CancelRun cancel, Command command) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (cancel.running().isPresent()) {
            return Effect.NONE;
        }
        return switch (command) {
            case OPEN -> {
                if (!cancel.proposed()) {
                    yield Effect.NONE;
                }
                // Enter in the confirmation: the only place gh-luna cancels a run
                long id = nextId();
                setRepoPopup(cancel.started(id));
                yield new Effect.CancelRun(id, state.open().repo(), cancel.run());
            }
            case OPEN_BROWSER -> browse(cancel.run().url());
            case CLOSE_OVERLAY -> setRepoPopup(cancel.back());
            default -> Effect.NONE;
        };
    }

    /**
     * GitHub accepted the cancel: it stops the jobs a few seconds later, so the run shows as cancelling until a read
     * says it finished, and the runs, and the run popup it came from, are read again until then.
     */
    public Effect onRunCancelled(long requestId, String message) {
        Optional<RepoPopup.CancelRun> cancel = runningCancel(requestId);
        if (cancel.isEmpty()) {
            return Effect.NONE;
        }
        WorkflowRun cancelling = cancel.get().run().asCancelling();
        setActions(state.open().work().actions().withRun(cancelling).withNotice(Optional.of(message)));
        Effect runs = loadRunsLater();
        if (cancel.get().back().isEmpty()) {
            setRepoPopup(Optional.empty());
            return runs;
        }
        long id = nextId();
        RepoPopup.Run back = cancel.get().back().get().withRun(cancelling).requesting(id);
        setRepoPopup(back);
        return new Effect.Batch(List.of(runs, followCancel(back)));
    }

    /** GitHub refused the cancel: the confirmation stays, with GitHub's reason, until Esc goes back. */
    public void onRunCancelRefused(long requestId, String message) {
        runningCancel(requestId).ifPresent(cancel -> setRepoPopup(cancel.withFailure("Not cancelled: " + message)));
    }

    private Optional<RepoPopup.CancelRun> runningCancel(long requestId) {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.CancelRun.class::isInstance)
                .map(RepoPopup.CancelRun.class::cast)
                .filter(cancel -> cancel.running().filter(id -> id == requestId).isPresent());
    }

    /** Reads the run of the popup and its jobs again a little later, while GitHub cancels it. */
    private Effect followCancel(RepoPopup.Run run) {
        RepoRef repo = state.open().repo();
        long runId = run.run().id();
        return new Effect.Batch(List.of(
                new Effect.LoadJobs(run.requestId(), repo, runId, DISPATCH_DELAY),
                new Effect.LoadRun(run.requestId(), repo, runId, DISPATCH_DELAY)));
    }

    /**
     * The key t on the actions tab: run the chosen workflow by hand, or the workflow of the run under the cursor. Its
     * file is read first, for its inputs.
     */
    private Effect openDispatch() {
        ActionsTab actions = state.open().work().actions();
        if (actions.filter().typing()) {
            return Effect.NONE;
        }
        return actions.workflow()
                .map(workflow -> openDispatch(workflow.id(), workflow.name()))
                .or(() -> actions.selected().map(run -> openDispatch(run.workflowId(), run.workflow())))
                .orElse(Effect.NONE);
    }

    private Effect openDispatch(long workflowId, String name) {
        long id = nextId();
        setRepoPopup(RepoPopup.Dispatch.loading(id, name, workflowId));
        return new Effect.LoadDispatch(id, state.open().repo(), workflowId);
    }

    /** The trigger of the workflow: the form opens on the default branch, or says why it cannot run by hand. */
    public void onDispatchForm(long requestId, Optional<WorkflowDispatch> form) {
        String ref = state.open() == null
                ? ""
                : state.open()
                        .info()
                        .filter(RepoInfo.Details.class::isInstance)
                        .map(info -> ((RepoInfo.Details) info).defaultBranch())
                        .orElse("");
        updateRepoPopup(
                requestId,
                RepoPopup.Dispatch.class,
                dispatch -> form.map(value -> dispatch.withForm(value, ref))
                        .orElseGet(() -> dispatch.withFailure(dispatch.name()
                                + " has no workflow_dispatch trigger: GitHub runs it on its own events only")));
    }

    public void onDispatchFormFailure(long requestId, String message) {
        updateRepoPopup(
                requestId,
                RepoPopup.Dispatch.class,
                dispatch -> dispatch.withFailure("Cannot read the workflow: " + message));
    }

    /**
     * The form: Tab, the arrows up and down, and Enter move between the fields; ← and → move in a text or change a
     * choice; Ctrl+S, or Enter on the last field, proposes the run, and Enter in the confirmation starts it.
     */
    private Effect dispatchCommand(RepoPopup.Dispatch dispatch, Command command) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (dispatch.running().isPresent()) {
            return Effect.NONE;
        }
        if (dispatch.proposed()) {
            return switch (command) {
                case OPEN -> startDispatch(dispatch);
                case CLOSE_OVERLAY -> setRepoPopup(dispatch.withProposed(false));
                default -> Effect.NONE;
            };
        }
        if (command == Command.CLOSE_OVERLAY) {
            return setRepoPopup(Optional.empty());
        }
        Optional<RepoPopup.Dispatch.Field> focused = dispatch.focused();
        if (!dispatch.writing() || focused.isEmpty()) {
            return Effect.NONE;
        }
        RepoPopup.Dispatch.Field field = focused.get();
        int last = dispatch.fields().size() - 1;
        return switch (command) {
            case SAVE -> proposeDispatch(dispatch);
            case OPEN ->
                dispatch.focus() == last
                        ? proposeDispatch(dispatch)
                        : setRepoPopup(dispatch.focusedOn(dispatch.focus() + 1));
            case NEXT_TAB, MOVE_DOWN -> setRepoPopup(dispatch.focusedOn(Math.min(last, dispatch.focus() + 1)));
            case PREVIOUS_TAB, MOVE_UP -> setRepoPopup(dispatch.focusedOn(Math.max(0, dispatch.focus() - 1)));
            case FOLD ->
                setRepoPopup(dispatch.withFocused(
                        field.choice()
                                ? field.cycled(-1)
                                : field.withText(field.text().left())));
            case UNFOLD ->
                setRepoPopup(dispatch.withFocused(
                        field.choice()
                                ? field.cycled(1)
                                : field.withText(field.text().right())));
            case HOME ->
                field.choice()
                        ? Effect.NONE
                        : setRepoPopup(
                                dispatch.withFocused(field.withText(field.text().home())));
            case END ->
                field.choice()
                        ? Effect.NONE
                        : setRepoPopup(
                                dispatch.withFocused(field.withText(field.text().end())));
            case BACKSPACE ->
                field.choice()
                        ? Effect.NONE
                        : setRepoPopup(
                                dispatch.withFocused(field.withText(field.text().backspace())));
            case DELETE ->
                field.choice()
                        ? Effect.NONE
                        : setRepoPopup(
                                dispatch.withFocused(field.withText(field.text().delete())));
            default -> Effect.NONE;
        };
    }

    /** Text typed into the form: a choice changes with space, a text field takes the text on one line. */
    private Effect typeIntoDispatch(RepoPopup.Dispatch dispatch, String text) {
        return dispatch.focused()
                .map(field -> field.choice()
                        ? (text.equals(" ") ? setRepoPopup(dispatch.withFocused(field.cycled(1))) : Effect.NONE)
                        : setRepoPopup(
                                dispatch.withFocused(field.withText(field.text().typed(text.replaceAll("\\R+", " "))))))
                .orElse(Effect.NONE);
    }

    /** Ctrl+S: the run waits for Enter in the confirmation, unless a field needs fixing first. */
    private Effect proposeDispatch(RepoPopup.Dispatch dispatch) {
        return dispatch.problem()
                .map(problem ->
                        setRepoPopup(dispatch.focusedOn(problem.field()).withNote(Optional.of(problem.message()))))
                .orElseGet(() -> setRepoPopup(dispatch.withProposed(true)));
    }

    /** Enter in the confirmation: the only place a workflow is run. */
    private Effect startDispatch(RepoPopup.Dispatch dispatch) {
        long id = nextId();
        setRepoPopup(dispatch.started(id));
        return new Effect.Dispatch(id, state.open().repo(), dispatch.workflowId(), dispatch.ref(), dispatch.inputs());
    }

    /**
     * GitHub accepted the run: the popup closes, and the runs are read again once GitHub has had time to start it. A
     * tab narrowed to another workflow narrows to the one just started, so its run shows.
     */
    public Effect onDispatched(long requestId) {
        Optional<RepoPopup.Dispatch> dispatch = runningDispatch(requestId);
        if (dispatch.isEmpty()) {
            return Effect.NONE;
        }
        setRepoPopup(Optional.empty());
        ActionsTab actions = state.open().work().actions();
        long started = dispatch.get().workflowId();
        if (actions.workflow().filter(workflow -> workflow.id() != started).isPresent()) {
            Optional<Workflow> workflow = dispatch.get().form().map(WorkflowDispatch::workflow);
            actions = actions.narrowedTo(workflow.filter(found -> found.id() == started), actions.requestId());
        }
        setActions(actions.withNotice(Optional.of("Started " + dispatch.get().name() + " on "
                + dispatch.get().ref() + ". Its run shows in a few seconds.")));
        return loadRunsLater();
    }

    /**
     * The key a on the actions tab: approve the run under the cursor, when GitHub holds it for a maintainer. Its pull
     * request is read first, for the warning.
     */
    private Effect openRunApproval() {
        ActionsTab actions = state.open().work().actions();
        if (actions.filter().typing()) {
            return Effect.NONE;
        }
        Optional<WorkflowRun> run = actions.selected();
        if (run.isEmpty()) {
            return Effect.NONE;
        }
        if (!run.get().awaitsApproval()) {
            setActions(actions.withNotice(
                    Optional.of(run.get().workflow() + " #" + run.get().number() + " does not wait for approval")));
            return Effect.NONE;
        }
        long id = nextId();
        setRepoPopup(RepoPopup.ApproveRun.loading(id, run.get()));
        return new Effect.LoadRunApproval(id, state.open().repo(), run.get());
    }

    private Effect approveRunCommand(RepoPopup.ApproveRun approve, Command command) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (approve.running().isPresent()) {
            return Effect.NONE;
        }
        return switch (command) {
            case OPEN -> {
                if (!approve.proposed()) {
                    yield Effect.NONE;
                }
                // Enter in the confirmation: the only place the actions tab approves a run
                long id = nextId();
                setRepoPopup(approve.started(id));
                yield new Effect.ApproveRuns(
                        id, state.open().repo(), approve.approval().orElseThrow());
            }
            // GitHub has its approve button on the pull request, not on the run
            case OPEN_BROWSER ->
                browse(approve.approval()
                        .filter(approval -> !approval.fromFork())
                        .flatMap(RunApproval::pull)
                        .map(this::pullUrl)
                        .orElse(approve.run().url()));
            case CLOSE_OVERLAY -> setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    public void onRunApproval(long requestId, RunApproval approval) {
        loadingApproval(requestId).ifPresent(approve -> setRepoPopup(approve.withApproval(approval)));
    }

    public void onRunApprovalFailure(long requestId, String message) {
        loadingApproval(requestId)
                .ifPresent(approve ->
                        setRepoPopup(approve.withFailure("Cannot read the pull request of this run: " + message)));
    }

    /** GitHub approved the run: the popup closes, and the runs are read again once GitHub has started it. */
    public Effect onRunsApproved(long requestId, String message) {
        if (runningApproval(requestId).isEmpty()) {
            return Effect.NONE;
        }
        setRepoPopup(Optional.empty());
        setActions(state.open().work().actions().withNotice(Optional.of(message)));
        return loadRunsLater();
    }

    /** GitHub refused the approval: the popup stays, with GitHub's reason. */
    public void onRunsApproveRefused(long requestId, String message) {
        runningApproval(requestId).ifPresent(approve -> setRepoPopup(approve.withFailure("Not approved: " + message)));
    }

    private Optional<RepoPopup.ApproveRun> loadingApproval(long requestId) {
        return approvalPopup()
                .filter(approve -> approve.requestId() == requestId
                        && approve.approval().isEmpty()
                        && approve.failure().isEmpty());
    }

    private Optional<RepoPopup.ApproveRun> runningApproval(long requestId) {
        return approvalPopup()
                .filter(approve ->
                        approve.running().filter(id -> id == requestId).isPresent());
    }

    private Optional<RepoPopup.ApproveRun> approvalPopup() {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.ApproveRun.class::isInstance)
                .map(RepoPopup.ApproveRun.class::cast);
    }

    /** GitHub creates the run of a dispatch a moment after it answers. */
    static final Duration DISPATCH_DELAY = Duration.ofSeconds(4);

    /**
     * Between two reads of a job whose log is followed: a few reads an hour, well within GitHub's limit, and none once
     * the job has finished or its view is closed.
     */
    static final Duration FOLLOW_INTERVAL = Duration.ofSeconds(10);

    /** GitHub refused the run: the form comes back as it was, with GitHub's reason. */
    public void onDispatchRefused(long requestId, String message) {
        runningDispatch(requestId)
                .ifPresent(dispatch -> setRepoPopup(dispatch.withNote(Optional.of("Not started: " + message))));
    }

    private Optional<RepoPopup.Dispatch> runningDispatch(long requestId) {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.Dispatch.class::isInstance)
                .map(RepoPopup.Dispatch.class::cast)
                .filter(dispatch ->
                        dispatch.running().filter(id -> id == requestId).isPresent());
    }

    /** The key C on a pull request: every check of its head commit. */
    private Effect openChecks() {
        if (waitsForComment()) {
            return Effect.NONE;
        }
        updatePull(pull -> pull.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(PullPopup.Checks.of())));
        return Effect.NONE;
    }

    private Effect checksCommand(PullPopup.Checks checks, Command command) {
        if (checks.log().isPresent()) {
            return logCommand(checks.log().get(), command, log -> setPopup(checks.withLog(log)));
        }
        PullScreen pull = state.open().work().pull().orElseThrow();
        // The approval or the re-run waits for Enter over the checks: no other key reaches them meanwhile
        if (pull.proposed().isPresent()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> confirmPull();
                case CLOSE_OVERLAY -> {
                    updatePull(current -> current.withProposed(Optional.empty())
                            .withPopup(Optional.of(checks.withChange(Optional.empty()))));
                    yield Effect.NONE;
                }
                default -> Effect.NONE;
            };
        }
        List<Check> items = pull.checks().map(PullDetail.Checks::items).orElse(List.of());
        Optional<Check> selected = items.isEmpty()
                ? Optional.empty()
                : Optional.of(items.get(Math.min(checks.cursor(), items.size() - 1)));
        int size = items.size();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(checks.moved(-1, size));
            case MOVE_DOWN -> setPopup(checks.moved(1, size));
            case PAGE_UP -> setPopup(checks.moved(-DEFAULT_PAGE_ROWS, size));
            case PAGE_DOWN -> setPopup(checks.moved(DEFAULT_PAGE_ROWS, size));
            case HOME -> setPopup(checks.moved(-FAR, size));
            case END -> setPopup(checks.moved(FAR, size));
            // Enter reads the log of a GitHub Actions job; o shows any check where it lives
            case OPEN ->
                selected.filter(check -> check.jobId().isPresent())
                        .map(check -> {
                            long id = nextId();
                            setPopup(checks.withLog(
                                    Optional.of(LogView.loading(id, check.name(), check.url(), OptionalInt.empty()))));
                            if (check.outcome() == Check.Outcome.PENDING) {
                                return (Effect) new Effect.ReadJob(
                                        id, state.open().repo(), check.jobId().get());
                            }
                            return (Effect) new Effect.LoadJobLog(
                                    id, state.open().repo(), check.jobId().get(), List.of());
                        })
                        .orElse(Effect.NONE);
            // A held run has no check to open: GitHub approves it on the page of the pull request
            case OPEN_BROWSER ->
                selected.map(check -> browse(check.url()))
                        .orElseGet(() -> pull.checks()
                                        .flatMap(PullDetail.Checks::approval)
                                        .isPresent()
                                ? browse(pullUrl(pull.number()))
                                : Effect.NONE);
            case APPROVE -> proposeApproveRuns(checks, pull);
            case REPLY ->
                selected.map(check -> proposeRerunCheck(checks, check)).orElseGet(() -> refuseRerun(pull));
            case REFRESH ->
                pull.busy() || pull.head().isEmpty() ? Effect.NONE : loadPull(Set.of(PullScreen.Part.CHECKS));
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /**
     * The key a in the checks popup: proposes to approve the workflow runs GitHub holds for a maintainer, as they were
     * read. The confirmation names them, the author and the fork, and warns about what they run.
     */
    private Effect proposeApproveRuns(PullPopup.Checks checks, PullScreen pull) {
        Optional<RunApproval> approval = pull.checks().flatMap(PullDetail.Checks::approval);
        if (approval.isEmpty()) {
            updatePull(current -> current.withNote(Optional.of(Note.refused("No workflow run waits for approval"))));
            return Effect.NONE;
        }
        setPopup(checks.withChange(Optional.of(new PullChange.ApproveRuns(approval.get()))));
        return proposePull(PullOperation.APPROVE_RUNS);
    }

    private String pullUrl(int number) {
        return "https://github.com/" + state.open().repo().fullName() + "/pull/" + number;
    }

    /** The key R in the checks popup without a check under the cursor: why nothing runs again. */
    private Effect refuseRerun(PullScreen pull) {
        if (pull.checks().isEmpty()) {
            return Effect.NONE;
        }
        String reason = pull.checks()
                .flatMap(PullDetail.Checks::approval)
                .map(RunApproval::runs)
                .map(runs -> runs.size() == 1
                        ? runs.getFirst().workflow() + " waits for approval: a approves it"
                        : runs.size() + " workflow runs wait for approval: a approves them")
                .orElse("No check to run again");
        updatePull(current -> current.withNote(Optional.of(Note.refused(reason))));
        return Effect.NONE;
    }

    /**
     * The key R in the checks popup: proposes to run the check under the cursor again on the same commit, as GitHub's
     * "Re-run" does. A commit status belongs to the service that set it, and a pending check is still running.
     */
    private Effect proposeRerunCheck(PullPopup.Checks checks, Check check) {
        if (!check.rerunnable()) {
            String reason = check.checkRunId().isEmpty()
                    ? check.name() + " is a commit status: only the service that set it can run it again"
                    : check.name() + " is still running";
            updatePull(current -> current.withNote(Optional.of(Note.refused(reason))));
            return Effect.NONE;
        }
        PullChange rerun = new PullChange.RerunCheck(
                check.name(), check.jobId(), check.checkRunId().orElseThrow());
        setPopup(checks.withChange(Optional.of(rerun)));
        return proposePull(PullOperation.RERUN_CHECK);
    }

    /** The log of a job takes the keys while it is open: it scrolls, jumps between steps, or closes. */
    private Effect logCommand(LogView log, Command command, Function<Optional<LogView>, Effect> set) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        if (command == Command.CLOSE_OVERLAY && log.selection().isPresent()) {
            return set.apply(Optional.of(log.selecting(Optional.empty(), log.scroll(), Integer.MAX_VALUE)));
        }
        if (command == Command.CLOSE_OVERLAY || command == Command.OPEN) {
            return set.apply(Optional.empty());
        }
        if (command == Command.OPEN_BROWSER) {
            return browse(log.url());
        }
        int visible = AppView.readerRows(height);
        if (log.live().isPresent()) {
            return followedCommand(log, command, visible, set);
        }
        LogText.Layout layout = log.layout(AppView.readerTextWidth(width));
        int last = layout.rows().size() - visible;
        int scroll = Clamp.to(log.scroll(), last);
        List<LogText.Line> lines = log.lines().orElse(List.of());
        if (!lines.isEmpty()) {
            int current = log.selection()
                    .map(LineSelection::cursor)
                    .orElse(layout.rows()
                            .get(Clamp.to(scroll, layout.rows().size() - 1))
                            .line());
            if (command == Command.MARK) {
                Optional<LineSelection> selected = log.selection().isPresent()
                        ? Optional.empty()
                        : Optional.of(new LineSelection(current, current));
                return set.apply(Optional.of(log.selecting(selected, scroll, last)));
            }
            if (log.selection().isPresent()) {
                Optional<LogView> extended = extended(log, log.selection().get(), layout, scroll, command, visible);
                if (extended.isPresent()) {
                    return set.apply(extended);
                }
            }
            if (command == Command.COPY_SHA) {
                int first = log.selection()
                        .map(LineSelection::first)
                        .orElse(layout.rows().get(scroll).line());
                int endRow = Math.min(layout.rows().size() - 1, scroll + visible - 1);
                int end = log.selection()
                        .map(LineSelection::last)
                        .orElse(layout.rows().get(endRow).line());
                return copyLog(
                        lines,
                        first,
                        end,
                        log.selection().isPresent() ? "the selected log lines" : "the visible log lines",
                        0);
            }
            if (command == Command.WORKTREES) {
                return copyLog(lines, 0, lines.size() - 1, "the whole log", log.dropped());
            }
            if (command == Command.COPILOT) {
                int depth = lines.get(current).groupDepth();
                if (depth > 0) {
                    int first = current;
                    while (first > 0
                            && !(lines.get(first).kind() == LogText.Kind.GROUP
                                    && lines.get(first).groupDepth() == depth)) {
                        first--;
                    }
                    int end = current;
                    while (end + 1 < lines.size()
                            && lines.get(end + 1).groupDepth() >= depth
                            && !(lines.get(end + 1).kind() == LogText.Kind.GROUP
                                    && lines.get(end + 1).groupDepth() == depth)) {
                        end++;
                    }
                    return copyLog(lines, first, end, "the log group", 0);
                }
                return set.apply(Optional.of(log.withNote(Note.refused("No group at this line"))));
            }
            if (command == Command.EDIT_TITLE) {
                if (layout.errors().isEmpty()) {
                    return set.apply(Optional.of(log.withNote(Note.refused("No error in this log"))));
                }
                int error = layout.rows().get(layout.errors().getFirst()).line();
                return copyLog(
                        lines,
                        Math.max(0, error - 2),
                        Math.min(lines.size() - 1, error + 2),
                        "the first error and its context",
                        0);
            }
        }
        OptionalInt step = scrollStep(command, Math.max(1, visible - 1));
        if (step.isPresent()) {
            return set.apply(Optional.of(log.scrolledTo(scroll + step.getAsInt(), last)));
        }

        return switch (command) {
            case FOLD -> set.apply(Optional.of(log.scrolledTo(layout.previousStep(scroll), last)));
            case UNFOLD -> set.apply(Optional.of(log.scrolledTo(layout.nextStep(scroll), last)));
            default -> Effect.NONE;
        };
    }

    /**
     * The selection taken where {@code command} moves, with its cursor kept on screen; empty for a key that moves
     * nothing. The arrows go line by line, the other keys by the rows on screen, as they scroll without a selection.
     */
    private static Optional<LogView> extended(
            LogView log, LineSelection selection, LogText.Layout layout, int scroll, Command command, int visible) {
        List<LogText.Row> rows = layout.rows();
        int lastLine = layout.lineStarts().size() - 1;
        int cursor = selection.cursor();
        int from = layout.lineStarts().get(cursor);
        int line;
        int top = scroll;
        switch (command) {
            case MOVE_UP -> line = cursor - 1;
            case MOVE_DOWN -> line = cursor + 1;
            case HOME -> line = 0;
            case END -> line = lastLine;
            case PAGE_UP, PAGE_DOWN -> {
                int step = scrollStep(command, Math.max(1, visible - 1)).orElseThrow();
                line = rows.get(Clamp.index(from + step, rows.size())).line();
                if (command == Command.PAGE_DOWN) {
                    // A line longer than the page would hold the cursor for ever
                    line = Math.max(line, cursor + 1);
                }
                top = scroll + step;
            }
            case FOLD -> {
                top = layout.previousStep(from);
                line = rows.get(top).line();
            }
            case UNFOLD -> {
                top = layout.nextStep(from);
                line = rows.get(top).line();
            }
            default -> {
                return Optional.empty();
            }
        }
        line = Clamp.to(line, lastLine);
        int last = rows.size() - visible;
        top = Clamp.to(top, last);
        int row = layout.lineStarts().get(line);
        int shown = row < top ? row : row >= top + visible ? row - visible + 1 : top;
        return Optional.of(log.selecting(Optional.of(selection.to(line)), shown, last));
    }

    private static Effect copyLog(List<LogText.Line> lines, int first, int last, String what, int dropped) {
        String text = LineSelection.copy(lines, first, last, LogText.Line::text);
        if (dropped > 0) {
            what += " (" + dropped + " lines omitted)";
        }
        return new Effect.Copy(text, what);
    }

    /** The steps of a job that runs: End follows the step that runs again, the other keys scroll them. */
    private Effect followedCommand(LogView log, Command command, int visible, Function<Optional<LogView>, Effect> set) {
        if (command == Command.END) {
            return set.apply(Optional.of(log.resumed(visible)));
        }
        int last = Math.max(0, log.live().get().steps().size() - visible);
        OptionalInt step = scrollStep(command, Math.max(1, visible - 1));
        if (step.isPresent()) {
            return set.apply(Optional.of(log.scrolledTo(log.scroll() + step.getAsInt(), last)));
        }
        return Effect.NONE;
    }

    static Effect browse(String url) {
        return url == null || url.isBlank() ? Effect.NONE : new Effect.OpenUrl(url);
    }

    /** The runs of the tab. The run popup open over it shows its run as they say it is now. */
    public Effect onRuns(long requestId, List<WorkflowRun> runs) {
        Optional<RepoPopup.Run> before = shownRun();
        updateActions(requestId, actions -> actions.withRuns(runs));
        if (state.open() != null
                && state.open().work().actions().requestId() == requestId
                && state.open().work().popup().orElse(null) instanceof RepoPopup.Run popup) {
            runs.stream()
                    .filter(run -> run.id() == popup.run().id())
                    .findFirst()
                    .ifPresent(run -> setRepoPopup(popup.withRun(run)));
        }
        Effect follow = runsWhileCancelling(requestId);
        Effect jobs = jobsOnceCancelled(before);
        return jobs == Effect.NONE ? follow : follow == Effect.NONE ? jobs : new Effect.Batch(List.of(follow, jobs));
    }

    /**
     * The runs read again later while one listed is being cancelled, so its state never stays stale: only while the
     * actions tab is shown, at the pace a followed log is read.
     */
    private Effect runsWhileCancelling(long requestId) {
        if (state.open() == null
                || state.open().work().actions().requestId() != requestId
                || state.open().work().section() != Section.ACTIONS
                || !state.open().work().actions().cancelling()) {
            return Effect.NONE;
        }
        long id = nextId();
        ActionsTab actions = state.open().work().actions();
        setActions(actions.requesting(id));
        return new Effect.LoadRuns(id, state.open().repo(), actions.workflow().map(Workflow::id), FOLLOW_INTERVAL);
    }

    public void onRunsFailure(long requestId, String message) {
        updateActions(requestId, actions -> actions.withFailure(message));
    }

    public void onRunsSignIn(long requestId) {
        updateActions(requestId, ActionsTab::needingSignIn);
    }

    private void updateActions(long requestId, UnaryOperator<ActionsTab> change) {
        if (state.open() == null || state.open().work().actions().requestId() != requestId) {
            return;
        }
        setActions(change.apply(state.open().work().actions()));
    }

    /**
     * The watch popup's read: the overview's field takes the state too, as it is the newer one. Empty when GitHub gave no
     * state: the popup then offers every state with none marked.
     */
    public void onWatching(long requestId, Optional<Subscription> current) {
        if (watchPopup().filter(watch -> watch.requestId() == requestId).isPresent()) {
            updateDetails(details -> details.withWatching(RepoInfo.Watching.read(current)));
        }
        updateRepoPopup(requestId, RepoPopup.Watch.class, popup -> popup.withCurrent(current));
    }

    public void onWatchingFailure(long requestId, String message) {
        updateRepoPopup(
                requestId,
                RepoPopup.Watch.class,
                popup -> popup.withFailure("Cannot read how you watch it: " + message));
    }

    /** GitHub has the new state: the popup stays, with it marked, and says so. */
    public void onWatched(long requestId, Subscription state, String message) {
        runningWatch(requestId).ifPresent(watch -> {
            updateDetails(details -> details.withWatching(RepoInfo.Watching.of(state)));
            setRepoPopup(watch.changed(state, message));
        });
    }

    /** GitHub refused the change: the popup stays on the state it has, with GitHub's reason. */
    public void onWatchRefused(long requestId, String message) {
        runningWatch(requestId).ifPresent(watch -> setRepoPopup(watch.withFailure("Not changed: " + message)));
    }

    private Optional<RepoPopup.Watch> runningWatch(long requestId) {
        return watchPopup()
                .filter(watch -> watch.running().filter(id -> id == requestId).isPresent());
    }

    private Optional<RepoPopup.Watch> watchPopup() {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.Watch.class::isInstance)
                .map(RepoPopup.Watch.class::cast);
    }

    public void onWorkflows(long requestId, List<Workflow> workflows) {
        Optional<Workflow> current = state.open() == null
                ? Optional.empty()
                : state.open().work().actions().workflow();
        updateRepoPopup(requestId, RepoPopup.Workflows.class, popup -> popup.withWorkflows(workflows, current));
    }

    public void onWorkflowsFailure(long requestId, String message) {
        updateRepoPopup(requestId, RepoPopup.Workflows.class, popup -> popup.withFailure(message));
    }

    /** The jobs of a run: the first read puts the cursor on the first failed job, a reread keeps it. */
    public void onJobs(long requestId, List<RunJob> jobs) {
        updateRun(requestId, run -> run.jobs().isPresent() ? run.withJobsKept(jobs) : run.withJobs(jobs));
    }

    /** A run read again with its jobs: the popup and the tab under it show it as it is now. */
    public Effect onRun(long requestId, WorkflowRun run) {
        if (state.jump().orElse(null) instanceof CodeJump.Loading read
                && read.id() == requestId
                && read.target().runId() == run.id()) {
            state = state.withJump(Optional.empty());
            Effect repo = jump(read.target());
            if (repo == Effect.NONE) return Effect.NONE;
            return new Effect.Batch(List.of(repo, selectTab(Section.ACTIONS), openRun(run)));
        }
        Optional<RepoPopup.Run> before = shownRun().filter(popup -> popup.requestId() == requestId);
        updateRun(requestId, popup -> {
            setActions(state.open().work().actions().withRun(run));
            return popup.withRun(run);
        });
        Effect jobs = jobsOnceCancelled(before);
        if (jobs != Effect.NONE) {
            return jobs;
        }
        // Still cancelling: the run and its jobs are read again later
        Optional<RepoPopup.Run> still = shownRun()
                .filter(popup -> popup.requestId() == requestId && popup.run().cancelling());
        if (before.filter(popup -> popup.run().cancelling()).isEmpty() || still.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setRepoPopup(still.get().requesting(id));
        return new Effect.Batch(List.of(
                new Effect.LoadJobs(id, state.open().repo(), run.id(), FOLLOW_INTERVAL),
                new Effect.LoadRun(id, state.open().repo(), run.id(), FOLLOW_INTERVAL)));
    }

    /** The run popup on screen, with nothing over it. */
    private Optional<RepoPopup.Run> shownRun() {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.Run.class::isInstance)
                .map(RepoPopup.Run.class::cast);
    }

    /**
     * The jobs of the run popup read once more when its run, cancelling in {@code before}, is now seen to have finished,
     * whichever read said so first: the jobs read beside it may be older. A new request id drops those older answers.
     */
    private Effect jobsOnceCancelled(Optional<RepoPopup.Run> before) {
        if (before.filter(popup -> popup.run().cancelling()).isEmpty()) {
            return Effect.NONE;
        }
        long runId = before.get().run().id();
        Optional<RepoPopup.Run> now = shownRun()
                .filter(popup -> popup.run().id() == runId && !popup.run().cancelling());
        if (now.isEmpty()) {
            return Effect.NONE;
        }
        long id = nextId();
        setRepoPopup(now.get().requesting(id));
        return new Effect.LoadJobs(id, state.open().repo(), runId);
    }

    public void onJobsFailure(long requestId, String message) {
        if (state.jump().orElse(null) instanceof CodeJump.Loading read
                && read.id() == requestId
                && read.target().runId() > 0) {
            showJump(new CodeJump.Failed(read.url(), message));
            return;
        }
        updateRun(requestId, run -> run.withFailure(message));
    }

    public void onArtifacts(long requestId, List<RunArtifact> artifacts) {
        updateRun(requestId, run -> run.withArtifacts(run.artifacts().with(artifacts)));
    }

    public void onArtifactsFailure(long requestId, String message) {
        updateRun(requestId, run -> run.withArtifacts(run.artifacts().failed(message)));
    }

    /** The run popup, also while its re-run or its cancel waits over it: the choices follow its jobs, and Esc shows them. */
    private void updateRun(long requestId, UnaryOperator<RepoPopup.Run> change) {
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.Rerun rerun
                && rerun.back().requestId() == requestId) {
            RepoPopup.Run back = change.apply(rerun.back());
            setRepoPopup(rerun.withBack(back));
            return;
        }
        // The same behind the cancel of the run: Esc there shows what was read meanwhile
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.CancelRun cancel
                && cancel.back().filter(back -> back.requestId() == requestId).isPresent()) {
            setRepoPopup(cancel.withBack(change.apply(cancel.back().get())));
            return;
        }
        updateRepoPopup(requestId, RepoPopup.Run.class, change);
    }

    /** The log of a job, for the run or the checks popup that asked for it, from its first error. */
    void onJobLog(long requestId, LogText.Cleaned log) {
        int textWidth = AppView.readerTextWidth(width);
        int visible = AppView.readerRows(height);
        updateLog(requestId, view -> view.withLines(log.lines(), log.steps(), log.dropped(), textWidth, visible));
    }

    public void onJobLogFailure(long requestId, String message) {
        updateLog(requestId, view -> view.withFailure(message));
    }

    /**
     * A job read while its log is followed. A job that still runs is read again later, while its log is open; one that
     * has finished has its log asked, with the steps it just read.
     */
    public Effect onJob(long requestId, RunJob job) {
        if (state.open() == null || openLog(requestId).isEmpty()) {
            return Effect.NONE;
        }
        if (job.outcome() == Check.Outcome.PENDING) {
            int visible = AppView.readerRows(height);
            updateLog(requestId, view -> view.following(job, visible));
            return new Effect.WaitJob(requestId, job.id(), FOLLOW_INTERVAL);
        }
        updateLog(requestId, LogView::asking);
        return new Effect.LoadJobLog(requestId, state.open().repo(), job.id(), job.steps());
    }

    /** The wait before the next read of a followed job is over: the job is read again while its log is open. */
    public Effect onJobDue(long requestId, long jobId) {
        if (state.open() == null) {
            return Effect.NONE;
        }
        return openLog(requestId)
                .filter(view -> view.live().isPresent())
                .map(view -> (Effect) new Effect.ReadJob(requestId, state.open().repo(), jobId))
                .orElse(Effect.NONE);
    }

    /** The log open under {@code requestId}, on the run popup or the checks popup. */
    private Optional<LogView> openLog(long requestId) {
        RepoWork work = state.open().work();
        if (work.popup().orElse(null) instanceof RepoPopup.Run run) {
            Optional<LogView> log = run.log().filter(view -> view.requestId() == requestId);
            if (log.isPresent()) {
                return log;
            }
        }
        if (work.pull().flatMap(PullScreen::popup).orElse(null) instanceof PullPopup.Checks checks) {
            return checks.log().filter(view -> view.requestId() == requestId);
        }
        return Optional.empty();
    }

    private void updateLog(long requestId, UnaryOperator<LogView> change) {
        if (state.open() == null) {
            return;
        }
        RepoWork work = state.open().work();
        if (work.popup().orElse(null) instanceof RepoPopup.Run run
                && run.log().filter(log -> log.requestId() == requestId).isPresent()) {
            setRepoPopup(run.withLog(run.log().map(change)));
            return;
        }
        if (work.pull().flatMap(PullScreen::popup).orElse(null) instanceof PullPopup.Checks checks
                && checks.log().filter(log -> log.requestId() == requestId).isPresent()) {
            updatePull(pull ->
                    pull.withPopup(Optional.of(checks.withLog(checks.log().map(change)))));
        }
    }

    // Releases

    /** Whether the releases tab is on screen, with no pull request or issue open over it. */
    private boolean onReleases() {
        return state.screen() == Screen.REPOSITORY
                && !state.open().work().detailOpen()
                && state.open().work().section() == Section.RELEASES;
    }

    private void setReleases(ReleasesTab releases) {
        setOpen(state.open().withWork(state.open().work().withReleases(releases)));
    }

    /** The qualifiers of the list on screen, suggested while its keyword is typed. */
    private List<String> qualifiers() {
        if (state.screen() == Screen.SEARCH) {
            return state.search().code().shown() ? CodeSearch.QUALIFIERS : GlobalSearch.QUALIFIERS;
        }
        if (state.screen() == Screen.FEED) {
            return Feed.QUALIFIERS;
        }
        if (state.onAgents()) {
            return AgentList.QUALIFIERS;
        }
        if (onActions()) {
            return ActionsTab.QUALIFIERS;
        }
        if (discussions.onTab()) {
            return DiscussionSearch.QUALIFIERS;
        }
        return onReleases() ? ReleasesTab.QUALIFIERS : ListFilter.QUALIFIERS;
    }

    /** Reads the releases again, as many pages as the tab holds. The releases on screen stay meanwhile. */
    private Effect loadReleases() {
        long id = nextId();
        ReleasesTab tab = state.open().work().releases();
        setReleases(tab.requesting(id));
        int pages = tab.releases().isPresent()
                ? Math.max(WorkClient.FIRST_PAGES, tab.paging().pages())
                : WorkClient.FIRST_PAGES;
        return new Effect.LoadReleases(id, state.open().repo(), pages);
    }

    /**
     * The next pages of releases, when the cursor nears the end of what the tab holds and GitHub has more. Not while
     * the releases are still arriving: the pages the tab holds are not settled yet.
     */
    private Effect growReleases() {
        ReleasesTab tab = state.open().work().releases();
        if (!tab.wantsMore()) {
            return Effect.NONE;
        }
        long id = nextId();
        setReleases(tab.growing(id));
        OptionalLong latest = tab.allRows().stream()
                .filter(Release::latest)
                .mapToLong(Release::id)
                .findFirst();
        return new Effect.LoadMoreReleases(
                id, tab.requestId(), state.open().repo(), tab.paging().pages(), latest);
    }

    /**
     * The releases after the ones the tab held: added at its end, the cursor where it was. Releases read for an earlier
     * read of the tab are dropped, since a refresh has replaced what they continue; a failure says why on the tab, and
     * the next move near the end asks again.
     */
    public void onMoreReleases(
            long requestId,
            long listsId,
            Optional<List<Release>> releases,
            ReleasesTab.Paging after,
            Optional<String> failure) {
        if (state.open() == null) {
            return;
        }
        ReleasesTab tab = state.open().work().releases();
        Optional<List<Release>> next = tab.requestId() == listsId ? releases : Optional.empty();
        ReleasesTab grown = tab.grown(requestId, next, after);
        if (grown == tab) {
            return;
        }
        setReleases(
                failure.isPresent()
                        ? grown.withNotice(Optional.of(Note.refused("Cannot read older releases: " + failure.get())))
                        : grown);
    }

    private Effect chooseReleaseBase() {
        ReleasesTab tab = state.open().work().releases();
        if (tab.selected().isEmpty()) {
            return Effect.NONE;
        }
        String head = tab.selected().get().tag();
        List<String> tags = tab.allRows().stream()
                .map(Release::tag)
                .filter(tag -> !tag.isBlank() && !tag.equals(head))
                .distinct()
                .toList();
        if (head.isBlank() || tags.isEmpty()) {
            String message = head.isBlank() ? "Missing release tag" : "Load a different tag to compare";
            setReleases(tab.withNotice(Optional.of(Note.refused(message))));
            return Effect.NONE;
        }
        return setRepoPopup(new RepoPopup.ReleaseBase(head, tags, 0));
    }

    private Effect releaseBaseCommand(RepoPopup.ReleaseBase pick, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case CLOSE_OVERLAY -> backTo(Optional.empty());
            case OPEN -> openCompare(pick.base(), pick.head(), Optional.empty());
            case MOVE_UP -> setRepoPopup(pick.moved(-1));
            case MOVE_DOWN -> setRepoPopup(pick.moved(1));
            case PAGE_UP -> setRepoPopup(pick.moved(-DEFAULT_PAGE_ROWS));
            case PAGE_DOWN -> setRepoPopup(pick.moved(DEFAULT_PAGE_ROWS));
            case HOME -> setRepoPopup(pick.moved(-FAR));
            case END -> setRepoPopup(pick.moved(FAR));
            default -> Effect.NONE;
        };
    }

    /** Enter on a release: its notes and files, from the list already read. */
    private Effect openRelease() {
        return state.open()
                .work()
                .releases()
                .selected()
                .map(release -> setRepoPopup(RepoPopup.ReleasePage.of(release)))
                .orElse(Effect.NONE);
    }

    /**
     * The key O: puts on the clipboard the link o opens. A release names its tag in the note, and in a release the
     * download link of the chosen file goes instead, or of the first file while the notes have the arrows.
     */
    private Effect copyLink(String url) {
        Optional<Release> release = state.screen() != Screen.REPOSITORY
                ? Optional.empty()
                : state.open().work().popup().orElse(null) instanceof RepoPopup.ReleasePage page
                        ? Optional.of(page.release())
                        : onReleases() ? state.open().work().releases().selected() : Optional.empty();
        if (release.isEmpty() || !release.get().url().equals(url)) {
            return new Effect.Copy(url, url);
        }
        if (state.open().work().popup().orElse(null) instanceof RepoPopup.ReleasePage page
                && page.selected().isPresent()) {
            Release.Asset asset = page.selected().get();
            return new Effect.Copy(asset.url(), "the link of " + asset.name());
        }
        return new Effect.Copy(url, "the link of " + release.get().tag());
    }

    /** A release takes the keys while it is open: the arrows go to the notes or the files, as Tab chose. */
    private Effect releaseCommand(RepoPopup.ReleasePage page, Command command) {
        int visible = AppView.releaseNotesRows(height, page.release());
        int last = CommentText.layout(
                                page.release().notes(),
                                AppView.readerTextWidth(width),
                                state.open().textLinks())
                        .size()
                - visible;
        Optional<Effect> linked = linkCommand(
                command,
                visible,
                page.scroll(),
                row -> setRepoPopup((page.onFiles() ? page.switched() : page).scrolledTo(row, last)));
        if (linked.isPresent()) {
            return linked.get();
        }
        IntFunction<Effect> step = delta ->
                setRepoPopup(page.onFiles() ? page.moved(delta) : page.scrolledTo(page.scroll() + delta, last));
        OptionalInt moved = scrollStep(command, Math.max(1, visible - 1));
        if (moved.isPresent()) {
            return step.apply(moved.getAsInt());
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case NEXT_TAB, PREVIOUS_TAB ->
                page.release().downloads().isEmpty() ? Effect.NONE : setRepoPopup(page.switched());
            case OPEN_BROWSER -> browse(page.release().url());
            case CLOSE_OVERLAY -> setRepoPopup(Optional.empty());
            default -> Effect.NONE;
        };
    }

    /**
     * The releases of the releases tab, for the read that asked for them. When a notification opened the tab, the
     * release it links gets the cursor and opens; one older than the releases listed is read by its id.
     */
    public Effect onReleases(long requestId, List<Release> releases) {
        return onReleases(requestId, releases, Optional.empty(), ReleasesTab.Paging.NONE);
    }

    /**
     * One report of the releases as their pages arrive: {@code saved} says they are a saved copy GitHub could not
     * replace, and {@code paging} how far back they reach and whether more of the read follows. A release a
     * notification links is read by its id only once the last report did not hold it.
     */
    public Effect onReleases(
            long requestId, List<Release> releases, Optional<String> saved, ReleasesTab.Paging paging) {
        updateReleases(requestId, tab -> tab.withReleases(releases, saved, paging));
        if (state.open() == null || state.open().work().releases().requestId() != requestId) {
            return Effect.NONE;
        }
        ReleasesTab tab = state.open().work().releases();
        if (tab.target().isEmpty()) {
            return Effect.NONE;
        }
        Optional<ReleasesTab> found = tab.onTarget();
        if (found.isPresent()) {
            setReleases(found.get());
            found.get().selected().ifPresent(this::showTargetRelease);
            return Effect.NONE;
        }
        if (paging.reading()) {
            return Effect.NONE;
        }
        long id = tab.target().getAsLong();
        setReleases(tab.targeting(OptionalLong.empty()));
        return new Effect.LoadRelease(requestId, state.open().repo(), id);
    }

    /**
     * The release a notification links, read by its id since the releases listed did not hold it. It joins the list, so
     * Esc on its page shows the tab with the cursor on it.
     */
    public void onRelease(long requestId, Release release) {
        if (state.open() == null || state.open().work().releases().requestId() != requestId) {
            return;
        }
        setReleases(state.open().work().releases().including(release));
        showTargetRelease(release);
    }

    public void onReleaseFailure(long requestId, String message) {
        updateReleases(requestId, tab -> tab.withNotice(Optional.of(Note.refused(message))));
    }

    /** Opens the release a notification links, unless the user already moved on to something else in the repository. */
    private void showTargetRelease(Release release) {
        RepoWork work = state.open().work();
        if (state.screen() == Screen.REPOSITORY
                && work.section() == Section.RELEASES
                && work.popup().isEmpty()
                && !work.detailOpen()) {
            setRepoPopup(RepoPopup.ReleasePage.of(release));
        }
    }

    public void onReleasesFailure(long requestId, String message) {
        updateReleases(requestId, tab -> tab.withFailure(message));
    }

    public void onReleasesSignIn(long requestId) {
        updateReleases(requestId, ReleasesTab::needingSignIn);
    }

    private void updateReleases(long requestId, UnaryOperator<ReleasesTab> change) {
        if (state.open() == null || state.open().work().releases().requestId() != requestId) {
            return;
        }
        setReleases(change.apply(state.open().work().releases()));
    }

    /**
     * What a copy reported: the note goes on the release open over the releases tab, on the tab, or else where a note
     * of the screen on view shows.
     */
    public void onCopied(Note note) {
        if (agents.state().popup().orElse(null) instanceof AgentPopup.Showing showing) {
            agents.setAgentPopup(showing.withNote(note.text()));
        } else if (state.screen() == Screen.REPOSITORY
                && state.open().work().popup().orElse(null) instanceof RepoPopup.Run run
                && run.log().isPresent()) {
            setRepoPopup(run.withLog(run.log().map(log -> log.withNote(note))));
        } else if (state.screen() == Screen.REPOSITORY
                && state.open().work().pull().flatMap(PullScreen::popup).orElse(null) instanceof PullPopup.Checks checks
                && checks.log().isPresent()) {
            setPopup(checks.withLog(checks.log().map(log -> log.withNote(note))));
        } else if (state.screen() == Screen.REPOSITORY
                && state.open().work().popup().orElse(null) instanceof RepoPopup.ReleasePage page) {
            setRepoPopup(page.withNote(Optional.of(note)));
        } else if (state.screen() == Screen.REPOSITORY
                && state.open().work().popup().orElse(null) instanceof SecurityPopup security) {
            setRepoPopup(security.withNote(note));
        } else if (onReleases()) {
            setReleases(state.open().work().releases().withNotice(Optional.of(note)));
        } else if (discussions.onTab() || discussions.shownDiscussion().isPresent()) {
            discussions.note(note);
        } else {
            showNote(note);
        }
    }

    // New issue

    /** The key n on the issues tab: the template chooser, once GitHub lists the repository's templates. */
    private Effect openNewIssue() {
        OpenRepo open = state.open();
        if (isBusy(open)) {
            setOpen(open.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        long id = nextId();
        // A bulk change waiting for Enter is dropped, so Enter in the popup never confirms it
        Dashboard.Bulk bulk = open.work().bulk();
        bulk = new Dashboard.Bulk(bulk.marked(), Optional.empty(), bulk.running(), bulk.note());
        setOpen(open.withNote(Optional.empty())
                .withWork(open.work().withBulk(bulk).withPopup(Optional.of(RepoPopup.NewIssue.loading(id)))));
        return new Effect.LoadIssueTemplates(id, open.repo());
    }

    /** The key n on an issue: the same flow, for an issue GitHub then adds as a sub-issue of this one. */
    private Effect openNewSubIssue() {
        return openEditor(_ -> {
            long id = nextId();
            OpenRepo open = state.open();
            int parent = open.work().issue().orElseThrow().number();
            setOpen(open.withWork(
                    open.work().withPopup(Optional.of(RepoPopup.NewIssue.loading(id, Optional.of(parent))))));
            return new Effect.LoadIssueTemplates(id, open.repo());
        });
    }

    public void onIssueTemplates(long requestId, IssueTemplates templates) {
        updateRepoPopup(requestId, RepoPopup.NewIssue.class, issue -> {
            RepoPopup.NewIssue loaded = issue.withTemplates(templates);
            // Nothing to choose: the editor opens at once on a blank issue
            return templates.templates().isEmpty() && templates.links().isEmpty()
                    ? loaded.withDraft(Optional.of(RepoPopup.NewIssue.Draft.of(IssueTemplate.blank())))
                    : loaded;
        });
    }

    public void onIssueTemplatesFailure(long requestId, String message) {
        updateRepoPopup(
                requestId,
                RepoPopup.NewIssue.class,
                issue -> issue.withFailure("Cannot read the issue templates: " + message));
    }

    /** The chooser, the editor, the confirmation or the running call, each with its own keys. */
    private Effect newIssueCommand(RepoPopup.NewIssue issue, Command command) {
        if (issue.destination().isPresent() && issue.writing()) {
            if (issue.preview().isPresent()) {
                if (command == Command.CLOSE_OVERLAY || command == Command.PREVIEW)
                    return setRepoPopup(issue.previewing(OptionalInt.empty()));
                if (command == Command.SAVE)
                    return newIssueCommand(issue.previewing(OptionalInt.empty()), Command.SAVE);
                int last = Math.max(
                        0,
                        CommentText.layout(
                                                issue.draft().get().body().text(),
                                                AppView.readerTextWidth(width),
                                                state.open().textLinks())
                                        .size()
                                - AppView.readerRows(height));
                return setRepoPopup(issue.previewing(OptionalInt.of(Clamp.to(
                        issue.preview().getAsInt()
                                + scrollStep(command, AppView.readerRows(height))
                                        .orElse(0),
                        last))));
            }
            if (command == Command.PREVIEW) return setRepoPopup(issue.previewing(OptionalInt.of(0)));
        }
        if (issue.destination().isPresent()
                && issue.running().isEmpty()
                && issue.draft().isEmpty()
                && command == Command.OPEN_BROWSER)
            return new Effect.OpenUrl(
                    "https://github.com/" + state.open().repo().fullName() + "/discussions/new");

        if (issue.running().isPresent()) {
            return command == Command.QUIT ? Effect.QUIT : Effect.NONE;
        }
        if (issue.proposed()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> createIssue(issue);
                case CLOSE_OVERLAY -> setRepoPopup(issue.withProposed(false));
                default -> Effect.NONE;
            };
        }
        if (issue.draft().isPresent()) {
            return draftCommand(issue, issue.draft().get(), command);
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(issue.moved(-1));
            case MOVE_DOWN -> setRepoPopup(issue.moved(1));
            case HOME -> setRepoPopup(issue.moved(-FAR));
            case END -> setRepoPopup(issue.moved(FAR));
            case CLOSE_OVERLAY -> setRepoPopup(Optional.empty());
            case OPEN -> chooseTemplate(issue);
            case OPEN_BROWSER -> openContactLink(issue);
            default -> Effect.NONE;
        };
    }

    /** Enter in the chooser: a template opens the editor on its text. A contact link opens with o only. */
    private Effect chooseTemplate(RepoPopup.NewIssue issue) {
        if (issue.loading()) {
            return Effect.NONE;
        }
        if (issue.destination().isPresent()) return discussions.choose(issue);
        int row = issue.clampedCursor();
        List<IssueTemplate> choices = issue.choices();
        if (row < choices.size()) {
            return setRepoPopup(issue.withDraft(Optional.of(RepoPopup.NewIssue.Draft.of(choices.get(row)))));
        }
        return Effect.NONE;
    }

    /** The key o in the chooser: the contact link under the cursor opens in the browser. */
    private Effect openContactLink(RepoPopup.NewIssue issue) {
        if (issue.loading()) {
            return Effect.NONE;
        }
        int link = issue.clampedCursor() - issue.choices().size();
        return link >= 0 && link < issue.links().size()
                ? browse(issue.links().get(link).url())
                : Effect.NONE;
    }

    /**
     * The editor: Tab moves between the title and the description, Enter on the title goes to the description, and
     * Ctrl+S proposes the issue. Esc with edits asks first, then goes back to the chooser.
     */
    private Effect draftCommand(RepoPopup.NewIssue issue, RepoPopup.NewIssue.Draft draft, Command command) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        Optional<Effect> picked = completionKey(issue, command, this::completingEdited);
        if (picked.isPresent()) {
            return picked.get();
        }
        if (command == Command.SAVE) {
            if (draft.issue().isEmpty()) {
                return setRepoPopup(issue.withDraft(Optional.of(draft.onTitle(true)))
                        .withNote(Optional.of(
                                issue.destination().isPresent()
                                        ? "A discussion needs a title"
                                        : "An issue needs a title")));
            }
            return setRepoPopup(issue.withProposed(true));
        }
        if (command == Command.CLOSE_OVERLAY) {
            if (draft.changed() && !draft.discarding()) {
                return setRepoPopup(issue.withDraft(Optional.of(draft.askingToDiscard())));
            }
            boolean chooser = issue.destination().isPresent() || issue.rows() > 1;
            return setRepoPopup(chooser ? Optional.of(issue.withDraft(Optional.empty())) : Optional.empty());
        }
        if (command == Command.NEXT_TAB || command == Command.PREVIOUS_TAB) {
            return editDraft(issue, draft.switched());
        }
        if (draft.onTitle()) {
            PullPopup.Title title = draft.title();
            return switch (command) {
                case FOLD -> editDraft(issue, draft.withTitle(title.left()));
                case UNFOLD -> editDraft(issue, draft.withTitle(title.right()));
                case HOME -> editDraft(issue, draft.withTitle(title.home()));
                case END -> editDraft(issue, draft.withTitle(title.end()));
                case BACKSPACE -> editDraft(issue, draft.withTitle(title.backspace()));
                case DELETE -> editDraft(issue, draft.withTitle(title.delete()));
                case OPEN, MOVE_DOWN -> editDraft(issue, draft.onTitle(false));
                default -> Effect.NONE;
            };
        }
        int width = AppView.bodyTextWidth(this.width);
        int page = Math.max(1, AppView.newIssueRows(height));
        TextEdit edit = draft.body();
        return switch (command) {
            case MOVE_UP ->
                edit.row() == 0 && TextEdit.chunkOf(TextEdit.starts(edit.lines().getFirst(), width), edit.column()) == 0
                        ? editDraft(issue, draft.onTitle(true))
                        : editDraft(issue, draft.withBody(edit.up(width)));
            case MOVE_DOWN -> editDraft(issue, draft.withBody(edit.down(width)));
            case PAGE_UP -> editDraft(issue, draft.withBody(edit.up(width, page)));
            case PAGE_DOWN -> editDraft(issue, draft.withBody(edit.down(width, page)));
            case FOLD -> editDraft(issue, draft.withBody(edit.left()));
            case UNFOLD -> editDraft(issue, draft.withBody(edit.right()));
            case HOME -> editDraft(issue, draft.withBody(edit.home()));
            case END -> editDraft(issue, draft.withBody(edit.end()));
            case BACKSPACE -> editDraft(issue, draft.withBody(edit.backspace()));
            case DELETE -> editDraft(issue, draft.withBody(edit.delete()));
            case OPEN -> editDraft(issue, draft.withBody(edit.newline()));
            default -> Effect.NONE;
        };
    }

    /** An edit of the draft: the reason an earlier Ctrl+S or GitHub gave goes, since the text changed. */
    private Effect editDraft(RepoPopup.NewIssue issue, RepoPopup.NewIssue.Draft draft) {
        return completingEdited(issue.withDraft(Optional.of(draft)));
    }

    /** Text typed or pasted into the new issue editor: the title stays on one line. */
    private Effect typeIntoDraft(RepoPopup.NewIssue issue, String text) {
        if (issue.preview().isPresent()) return Effect.NONE;
        RepoPopup.NewIssue.Draft draft = issue.draft().orElseThrow();
        return editDraft(
                issue,
                draft.onTitle()
                        ? draft.withTitle(draft.title().typed(text.replaceAll("\\R+", " ")))
                        : draft.withBody(draft.body().typed(text)));
    }

    /** Enter in the confirmation: the only place a new issue is sent to GitHub. */
    private Effect createIssue(RepoPopup.NewIssue issue) {
        if (issue.destination().isPresent()) return discussions.create(issue);
        Optional<IssueDraft> draft = issue.draft().flatMap(RepoPopup.NewIssue.Draft::issue);
        if (draft.isEmpty()) {
            return setRepoPopup(issue.withProposed(false));
        }
        long id = nextId();
        setRepoPopup(issue.started(id));
        return new Effect.CreateIssue(id, state.open().repo(), draft.get(), issue.parent());
    }

    /**
     * GitHub created the issue: the popup closes on it, opened, and the list is read again to show it. An issue
     * assigned to the user joins the dashboard's assigned tile now, not when GitHub's search catches up.
     */
    public Effect onIssueCreated(long requestId, IssueDraft.Created created) {
        return onIssueCreated(requestId, created, Optional.empty());
    }

    /**
     * GitHub created the issue, and {@code unlinked} says why it could not make it a sub-issue when it was meant as one.
     * A sub-issue leaves the open issue on screen, its linked items read again to list it.
     */
    public Effect onIssueCreated(long requestId, IssueDraft.Created created, Optional<String> unlinked) {
        Optional<RepoPopup.NewIssue> issue = runningNewIssue(requestId);
        if (issue.isEmpty()) {
            return Effect.NONE;
        }
        countAuthorsAgain();
        OpenRepo open = state.open();
        issue.get()
                .draft()
                .flatMap(RepoPopup.NewIssue.Draft::issue)
                .filter(draft -> assignsTheUser(draft.assignees()))
                .ifPresent(draft ->
                        setDashboard(state.dashboard().withAssigned(createdItem(open.repo(), draft, created), true)));
        String dropped = created.typeDropped()
                .map(type -> " without the type " + type + ", which GitHub refused")
                .orElse("");
        String text = "Created #" + created.number() + dropped;
        Optional<Integer> parent = issue.get().parent();
        if (parent.isPresent() && issueOpen() && open.work().issue().get().number() == parent.get()) {
            Note note = unlinked.map(reason -> Note.refused(text + "; not added as a sub-issue: " + reason))
                    .orElseGet(() -> new Note(
                            true, "Created #" + created.number() + " as a sub-issue of #" + parent.get() + dropped));
            setOpen(open.withWork(open.work().withPopup(Optional.empty())));
            updateIssue(current -> current.withNote(Optional.of(note)));
            return new Effect.Batch(List.of(loadIssue(EnumSet.of(IssueScreen.Part.LINKED)), loadIssueList()));
        }
        setOpen(open.withWork(open.work()
                .withPopup(Optional.empty())
                .withSection(Section.ISSUES)
                .withIssue(Optional.of(
                        IssueScreen.opening(created.number(), false).withNote(Optional.of(new Note(true, text)))))));
        return new Effect.Batch(List.of(loadIssue(IssueScreen.Part.all()), loadIssueList()));
    }

    private boolean assignsTheUser(List<String> assignees) {
        Optional<String> login = state.picker().login();
        return login.isPresent() && assignees.stream().anyMatch(login.get()::equalsIgnoreCase);
    }

    private WorkItem createdItem(RepoRef repo, IssueDraft draft, IssueDraft.Created created) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                repo,
                created.number(),
                draft.title(),
                state.picker().login().orElse(""),
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                draft.labels(),
                now(),
                created.url(),
                Map.of(),
                false,
                Family.NONE,
                draft.assignees());
    }

    /** GitHub refused the issue: the editor comes back with the text as it was, and GitHub's reason under it. */
    public void onIssueRefused(long requestId, String message) {
        runningNewIssue(requestId)
                .ifPresent(issue -> setRepoPopup(issue.withNote(Optional.of("Not created: " + message))));
    }

    private Optional<RepoPopup.NewIssue> runningNewIssue(long requestId) {
        if (state.open() == null) {
            return Optional.empty();
        }
        return state.open()
                .work()
                .popup()
                .filter(RepoPopup.NewIssue.class::isInstance)
                .map(RepoPopup.NewIssue.class::cast)
                .filter(issue -> issue.running().filter(id -> id == requestId).isPresent());
    }

    /**
     * The branch picker: typing filters, Enter proposes the switch, Delete offers the ways to delete the branch, Esc
     * clears the filter, then closes.
     */
    private Effect branchCommand(RepoPopup.Branches branches, Command command) {
        if (branches.deletion().isPresent()) {
            return deletionCommand(branches, branches.deletion().get(), command);
        }
        int page = Math.max(1, AppView.readerRows(height) - 2);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(branches.moved(-1));
            case MOVE_DOWN -> setRepoPopup(branches.moved(1));
            case PAGE_UP -> setRepoPopup(branches.moved(-page));
            case PAGE_DOWN -> setRepoPopup(branches.moved(page));
            case HOME -> setRepoPopup(branches.moved(-FAR));
            case END -> setRepoPopup(branches.moved(FAR));
            case BACKSPACE ->
                branches.filter().isEmpty()
                        ? Effect.NONE
                        : setRepoPopup(branches.withFilter(erasedFrom(branches.filter())));
            case CLOSE_OVERLAY ->
                branches.filter().isEmpty() ? setRepoPopup(Optional.empty()) : setRepoPopup(branches.withFilter(""));
            case OPEN -> chooseBranch(branches);
            case DELETE -> offerDeletion(branches);
            case COMPLETE -> {
                String completed = completedIn(branches.filter(), branches.qualifiers());
                yield completed.equals(branches.filter()) ? Effect.NONE : setRepoPopup(branches.withFilter(completed));
            }
            case MARK_ALL -> markAllBranches(branches);
            default -> Effect.NONE;
        };
    }

    /** The ways to delete a branch: the arrows choose, Enter proposes the one under the cursor, Esc goes back. */
    private Effect deletionCommand(RepoPopup.Branches branches, RepoPopup.Branches.Deletion deletion, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setRepoPopup(branches.withDeletion(Optional.of(deletion.moved(-1))));
            case MOVE_DOWN -> setRepoPopup(branches.withDeletion(Optional.of(deletion.moved(1))));
            case HOME -> setRepoPopup(branches.withDeletion(Optional.of(deletion.moved(-FAR))));
            case END -> setRepoPopup(branches.withDeletion(Optional.of(deletion.moved(FAR))));
            case CLOSE_OVERLAY -> setRepoPopup(branches.withDeletion(Optional.empty()));
            case OPEN -> deletion.selected().isPresent() ? propose(RepoOperation.DELETE_BRANCH) : Effect.NONE;
            default -> Effect.NONE;
        };
    }

    private Map<String, AgentQuestion> agentsOn(RepoPopup.Branches branches) {
        return agents.state().onBranches(branches.folders());
    }

    /** Why {@code branch} cannot be deleted, or nothing: an agent at work on it keeps it, on its remotes too. */
    private Optional<String> branchRefusal(
            RepoPopup.Branches branches, Map<String, AgentQuestion> working, GitBranch branch) {
        return Optional.ofNullable(working.get(branch.name()))
                .flatMap(AgentState::keeps)
                .or(() -> RepoPlan.deleteBranchRefusal(state.open(), branch));
    }

    /** Space in the picker: marks the branch under the cursor, or unmarks it. The default branch is never marked. */
    private Effect markBranch(RepoPopup.Branches branches) {
        Optional<GitBranch> selected = branches.selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        boolean marking = !branches.marked().contains(selected.get().name());
        Optional<String> refusal =
                marking ? branchRefusal(branches, agentsOn(branches), selected.get()) : Optional.empty();
        return setRepoPopup(refusal.map(branches::withFailure).orElseGet(branches::toggledMark));
    }

    /**
     * Ctrl+A in the picker: marks every branch shown that space could mark, or unmarks them when all are marked. When
     * none of them can be marked, says why for the first.
     */
    private Effect markAllBranches(RepoPopup.Branches branches) {
        List<GitBranch> shown = branches.shown();
        if (shown.isEmpty()) {
            return Effect.NONE;
        }
        Map<String, AgentQuestion> working = agentsOn(branches);
        RepoPopup.Branches marked = branches.markedAll(
                branch -> branchRefusal(branches, working, branch).isEmpty());
        if (marked == branches) {
            return setRepoPopup(branches.withFailure(
                    branchRefusal(branches, working, shown.getFirst()).orElseThrow()));
        }
        return setRepoPopup(marked);
    }

    /**
     * Delete in the picker: the ways to delete the marked branches, or the one under the cursor, while git counts the
     * commits each would lose. The repository's default branch is never offered, nor the checked-out branch here.
     */
    private Effect offerDeletion(RepoPopup.Branches branches) {
        List<GitBranch> targets = new ArrayList<>(branches.targets());
        if (targets.isEmpty()) {
            return Effect.NONE;
        }
        Map<String, AgentQuestion> working = agentsOn(branches);
        // An agent started on a marked one since: it stays, and the others can still go
        List<Kept> kept = new ArrayList<>();
        for (GitBranch branch : List.copyOf(targets)) {
            Optional.ofNullable(working.get(branch.name()))
                    .flatMap(AgentState::keeps)
                    .filter(_ -> targets.size() > 1)
                    .ifPresent(why -> {
                        targets.remove(branch);
                        kept.add(new Kept(branch.name(), why));
                    });
        }
        for (GitBranch branch : targets) {
            Optional<String> refusal = branchRefusal(branches, working, branch);
            if (refusal.isPresent()) {
                return setRepoPopup(branches.withFailure(refusal.get()));
            }
        }
        long id = nextId();
        RepoPopup.Branches.Deletion deletion = RepoPopup.Branches.Deletion.of(id, targets, branches.current(), kept);
        if (deletion.choices().isEmpty()) {
            String name = targets.getFirst().name();
            return setRepoPopup(branches.withFailure(
                    targets.size() == 1
                            ? "You are on " + name + ": switch to another branch to delete it"
                            : "Nothing to delete: the marked branches are checked out, here or in a worktree"));
        }
        setRepoPopup(branches.withDeletion(Optional.of(deletion)));
        return new Effect.CountLostCommits(
                id,
                state.open().path().orElseThrow(),
                deletion.choices().stream()
                        .map(RepoPopup.Branches.Choice::deletions)
                        .toList());
    }

    private Effect chooseBranch(RepoPopup.Branches branches) {
        if (branches.onNew()) {
            setRepoPopup(branches.creating(branches.newName().orElseThrow()));
            return propose(RepoOperation.CREATE_BRANCH);
        }
        Optional<String> selected = branches.selected().map(GitBranch::name);
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        Optional<String> refusal = RepoPlan.switchRefusal(state.open());
        if (refusal.isPresent() && !selected.get().equals(branches.current())) {
            return setRepoPopup(branches.withFailure(refusal.get()));
        }
        if (selected.get().equals(branches.current())) {
            setRepoPopup(Optional.empty());
            setOpen(state.open().withNote(Optional.of(Note.info("Already on " + selected.get()))));
            return Effect.NONE;
        }
        setRepoPopup(branches.withChosen(selected));
        return propose(RepoOperation.SWITCH_BRANCH);
    }

    /** The file viewer: the arrows scroll, ← and → shift long lines, Esc or Enter closes. */
    private Effect fileCommand(RepoPopup.File file, Command command) {
        if (file.blaming().isPresent()) {
            return blameCommand(file, file.blaming().get(), command);
        }
        int visible = AppView.readerRows(height);
        int rows = file.laidOut()
                ? CommentText.layout(
                                file.text().orElse(""),
                                AppView.readerTextWidth(width),
                                state.open().links(file.path(), file.commit()))
                        .size()
                : file.lineCount();
        int last = rows - visible;
        Optional<Effect> linked =
                linkCommand(command, visible, file.scroll(), row -> setRepoPopup(file.scrolledTo(row, last)));
        if (linked.isPresent()) {
            return linked.get();
        }
        OptionalInt step = scrollStep(command, Math.max(1, visible - 1));
        if (step.isPresent()) {
            return setRepoPopup(file.scrolledTo(file.scroll() + step.getAsInt(), last));
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case FOLD -> setRepoPopup(file.shifted(-SHIFT));
            case UNFOLD -> setRepoPopup(file.shifted(SHIFT));
            case CLOSE_OVERLAY, OPEN -> backTo(file.back());
            case EDIT_TITLE -> editFile(file.path());
            case OPEN_BROWSER ->
                file.commit()
                        .map(commit -> browse("https://github.com/"
                                + state.open().repo().fullName() + "/blob/" + commit + "/" + file.path()
                                + (file.line().isPresent() ? "#L" + (file.line().getAsInt() + 1) : "")))
                        .orElse(Effect.NONE);
            case BRANCHES -> openBlame(file);
            default -> Effect.NONE;
        };
    }

    /**
     * The key b in the file viewer: who last changed each line, from GitHub at the file's commit, or from git for the
     * clone's file as it is on disk. The cursor starts on the first line in view.
     */
    private Effect openBlame(RepoPopup.File file) {
        if (file.text().isEmpty()) {
            return Effect.NONE;
        }
        OpenRepo open = state.open();
        long id = nextId();
        int top = Math.min(file.scroll(), Math.max(0, file.lineCount() - 1));
        setRepoPopup(file.withBlaming(Optional.of(RepoPopup.Blaming.loading(id).withCursor(file.laidOut() ? 0 : top)))
                .scrolledTo(file.laidOut() ? 0 : file.scroll(), file.lineCount() - AppView.readerRows(height)));
        return new Effect.LoadBlame(id, open.repo(), open.path(), file.path(), file.commit());
    }

    /**
     * The blame over a file: the arrows move a cursor along the lines, Enter shows the diff of the line's commit, o
     * opens that commit on GitHub, and b or Esc goes back to the plain file. Over the diff, Esc goes back to the blame.
     */
    private Effect blameCommand(RepoPopup.File file, RepoPopup.Blaming blaming, Command command) {
        String repoUrl = "https://github.com/" + state.open().repo().fullName();
        Function<RepoPopup.Blaming, Effect> set = next -> setRepoPopup(file.withBlaming(Optional.of(next)));
        if (blaming.diff().isPresent()) {
            PullPopup.Diff shown = blaming.diff().get();
            return switch (command) {
                case NEXT_TAB, PREVIOUS_TAB -> Effect.NONE;
                case OPEN_BROWSER ->
                    shown.commit()
                            .map(commit -> browse(atLines(
                                    repoUrl + "/commit/" + commit.sha(),
                                    shown,
                                    file.commit().isPresent())))
                            .orElse(Effect.NONE);
                default ->
                    diffCommand(
                            shown,
                            command,
                            file.commit().isPresent(),
                            diff -> set.apply(blaming.withDiff(Optional.of(diff))),
                            () -> set.apply(blaming.withDiff(Optional.empty())));
            };
        }
        int visible = AppView.readerRows(height);
        OptionalInt step = scrollStep(command, Math.max(1, visible - 1));
        if (step.isPresent()) {
            int cursor = Clamp.index(blaming.cursor() + step.getAsInt(), file.lineCount());
            int scroll = Math.min(file.scroll(), cursor);
            scroll = Math.max(scroll, cursor - visible + 1);
            return setRepoPopup(file.withBlaming(Optional.of(blaming.withCursor(cursor)))
                    .scrolledTo(scroll, file.lineCount() - visible));
        }
        Optional<Blame.Range> chosen = blaming.chosen().filter(Blame.Range::committed);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case FOLD -> setRepoPopup(file.shifted(-SHIFT));
            case UNFOLD -> setRepoPopup(file.shifted(SHIFT));
            case BRANCHES, CLOSE_OVERLAY -> setRepoPopup(file.withBlaming(Optional.empty()));
            case EDIT_TITLE -> editFile(file.path());
            case OPEN_BROWSER ->
                chosen.map(range -> browse(repoUrl + "/commit/" + range.commit().sha()))
                        .orElse(Effect.NONE);
            case OPEN ->
                chosen.map(range -> {
                            Commit commit = range.commit();
                            OpenRepo open = state.open();
                            if (open.path().isPresent() && file.commit().isEmpty()) {
                                long id = nextId();
                                set.apply(blaming.withDiff(Optional.of(PullPopup.Diff.loading(id, commit))));
                                return (Effect) new Effect.LoadLocalCommitDiff(
                                        id, open.path().get(), commit.sha());
                            }
                            return commitDiff(commit, diff -> set.apply(blaming.withDiff(Optional.of(diff))));
                        })
                        .orElse(Effect.NONE);
            default -> Effect.NONE;
        };
    }

    /** The blame of the file in the viewer, for the read that asked for it. */
    public void onBlame(long requestId, Blame blame) {
        updateBlaming(requestId, blaming -> blaming.withBlame(blame));
    }

    public void onBlameFailure(long requestId, String message) {
        updateBlaming(requestId, blaming -> blaming.withFailure(message));
    }

    private void updateBlaming(long requestId, UnaryOperator<RepoPopup.Blaming> change) {
        if (state.open() != null
                && state.open().work().popup().orElse(null) instanceof RepoPopup.File file
                && file.blaming()
                        .filter(blaming -> blaming.requestId() == requestId)
                        .isPresent()) {
            setRepoPopup(file.withBlaming(file.blaming().map(change)));
        }
    }

    /** The key e on the overview of a clone: the file under the cursor in the user's editor. A folder does nothing. */
    private Effect editSelectedFile() {
        return state.open()
                .work()
                .files()
                .selected()
                .filter(row -> !row.node().directory())
                .map(row -> editFile(row.node().path()))
                .orElse(Effect.NONE);
    }

    /** The request id of a popup read before the file over it was edited: Esc back to it reads it again. */
    private static final long OUTDATED = -1;

    private static RepoPopup outdated(RepoPopup back) {
        return switch (back) {
            case RepoPopup.Changes changes ->
                new RepoPopup.Changes(changes.diff().rereading(OUTDATED));
            case RepoPopup.Search search -> search.rereading(OUTDATED);
            default -> back;
        };
    }

    private Effect editFile(String path) {
        return state.open()
                .path()
                .<Effect>map(checkout -> new Effect.EditFile(checkout, path))
                .orElse(Effect.NONE);
    }

    /**
     * Back from the editor: the clone is read again for its changes, and the file viewer, when it shows the file, reads
     * it again. A failure to start the editor, or an editor that failed, is reported.
     */
    public Effect onEdited(Path checkout, String path, Optional<String> failure) {
        OpenRepo open = state.open();
        if (state.screen() != Screen.REPOSITORY
                || open == null
                || !open.path().filter(checkout::equals).isPresent()) {
            return Effect.NONE;
        }
        if (failure.isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(failure.get()))));
        }
        Effect shown = rereadClonePopup();
        // A read still running started before the edit: this one replaces it
        return Effect.all(shown, isBusy(state.open()) ? Effect.NONE : reloadClone());
    }

    /** Columns ← and → shift a file sideways. */
    private static final int SHIFT = 8;

    /** Empty when the operation is allowed now, otherwise the reason in words. */
    private Optional<String> refusal(OpenRepo open, RepoOperation operation) {
        RepoPlan plan = RepoPlan.of(open);
        if (operation == RepoOperation.TRACK_DEFAULT) {
            return untracking(open)
                    ? Optional.empty()
                    : Optional.of("The default branch already has a branch to pull from");
        }
        if (operation == RepoOperation.ADD_FORK_REMOTE) {
            return open.path().isEmpty() && RepoPlan.forkParent(open).isPresent()
                    ? Optional.empty()
                    : Optional.of("The clone or fork changed. Try again.");
        }
        if (operation == RepoOperation.SYNC_FORK) {
            return plan.syncFork().isPresent() ? Optional.empty() : Optional.of(syncRefusal(open.info()));
        }
        if (operation == RepoOperation.STAR || operation == RepoOperation.UNSTAR) {
            return RepoPlan.starRefusal(open, operation);
        }
        if (operation == RepoOperation.RESET) {
            return RepoPlan.resetRefusal(open);
        }
        if (operation == RepoOperation.TRUST) {
            return open.path().isPresent() ? Optional.empty() : Optional.of("Not cloned: there is no folder to trust");
        }
        if (operation == RepoOperation.PUSH) {
            return RepoPlan.pushRefusal(open);
        }
        if (operation == RepoOperation.CREATE_BRANCH) {
            return RepoPlan.createBranchRefusal(open)
                    .or(() -> creatingBranch(open)
                            ? Optional.empty()
                            : Optional.of("Type the new branch's name in the branch picker: press b"));
        }
        if (operation == RepoOperation.UPDATE_DEFAULT) {
            return RepoPlan.updateDefaultRefusal(open);
        }
        if (operation == RepoOperation.SWITCH_AND_UPDATE) {
            return RepoPlan.switchAndUpdateRefusal(open);
        }
        if (operation == RepoOperation.PULL) {
            return RepoPlan.pullBranchRefusal(open);
        }
        if (operation == RepoOperation.DELETE_BRANCH) {
            return RepoPlan.createBranchRefusal(open)
                    .or(() -> chosenDeletion(open).isPresent()
                            ? Optional.empty()
                            : Optional.of("Pick a branch to delete first: press b, then Delete"))
                    .or(() -> chosenDeletion(open).stream()
                            .flatMap(choice -> choice.deletions().stream())
                            .flatMap(deletion -> deletion.remote().stream())
                            .filter(remote -> open.git()
                                    .filter(git -> git.blocked().contains(remote))
                                    .isPresent())
                            .findFirst()
                            .map(RepoPlan::blockedWords));
        }
        if (operation == RepoOperation.SWITCH_BRANCH) {
            return RepoPlan.switchRefusal(open)
                    .or(() -> chosenBranch(open).isPresent()
                            ? Optional.empty()
                            : Optional.of("Pick a branch first: press b"));
        }
        boolean offered = plan.update()
                .or(plan::cloneOffer)
                .map(RepoPlan.Offer::operation)
                .filter(operation::equals)
                .isPresent();
        return offered
                ? Optional.empty()
                : Optional.of(
                        plan.blocked().orElse("Nothing to " + operation.label().toLowerCase(Locale.ROOT)));
    }

    private static String syncRefusal(Optional<RepoInfo> info) {
        if (info.isEmpty()) {
            return "Still asking GitHub whether this is a fork";
        }
        return switch (info.get()) {
            case RepoInfo.Details _ -> "This is not a fork: there is nothing to sync";
            case RepoInfo.Unavailable unavailable -> "Cannot tell whether this is a fork: " + unavailable.reason();
            case RepoInfo.Gone gone -> RepoPlan.goneWords(gone);
        };
    }

    /** The facts from GitHub, for the repository on screen. */
    public Effect onRepoInfo(long requestId, RepoInfo info) {
        if (isCurrent(requestId)) {
            // A refresh keeps the topics shown until they are read again
            Optional<List<String>> shown = state.open()
                    .info()
                    .filter(RepoInfo.Details.class::isInstance)
                    .flatMap(old -> ((RepoInfo.Details) old).topics());
            if (info instanceof RepoInfo.Details details && details.topics().isEmpty() && shown.isPresent()) {
                info = details.withTopics(shown.get());
            }
            // And the licence, read with the watch state; the watch state is not kept, since it says it is being asked
            Optional<String> licence = state.open()
                    .info()
                    .filter(RepoInfo.Details.class::isInstance)
                    .flatMap(old -> ((RepoInfo.Details) old).licence());
            if (info instanceof RepoInfo.Details details && details.licence().isEmpty() && licence.isPresent()) {
                info = details.withLicence(licence);
            }
            // And the stars, read with them too
            Optional<RepoInfo.Stars> stars = state.open()
                    .info()
                    .filter(RepoInfo.Details.class::isInstance)
                    .flatMap(old -> ((RepoInfo.Details) old).stars());
            if (info instanceof RepoInfo.Details details && details.stars().isEmpty() && stars.isPresent()) {
                info = details.withStars(stars.get());
            }
            setOpen(state.open().withInfo(info));
            // The tab on screen goes with the discussions: turned off, or no longer known to be on
            if (!Section.shown(state.open().info()).contains(state.open().work().section())) {
                setOpen(state.open().withWork(state.open().work().withSection(Section.OVERVIEW)));
            }
            if (pendingDiscussion.filter(target -> target.id() == requestId).isPresent()) {
                var pending = pendingDiscussion.get();
                int number = pending.number();
                pendingDiscussion = Optional.empty();
                OpenRepo open = state.open();
                if (open.work().section() != Section.OVERVIEW
                        || open.work().detailOpen()
                        || state.repoPopup().isPresent()
                        || state.screen() != Screen.REPOSITORY) return Effect.NONE;
                if (!Section.shown(open.info()).contains(Section.DISCUSSIONS)) {
                    setOpen(open.withNote(Optional.of(Note.refused(
                            "Discussions unavailable for " + open.repo().fullName()))));
                    return Effect.NONE;
                }
                if (pending.title().isPresent()) {
                    String title = pending.title().get();
                    setOpen(open.withWork(open.work().withSection(Section.DISCUSSIONS)));
                    return discussions.byTitle(title);
                }
                long id = nextId();
                setOpen(open.withWork(open.work()
                        .withSection(Section.DISCUSSIONS)
                        .withDiscussion(
                                Optional.of(DiscussionScreen.linked(id, number).focusing(pending.focus())))));
                return new Effect.LoadDiscussion(id, open.repo(), number);
            }
            offerTracking();
        }
        return Effect.NONE;
    }

    /** The licence, how the user watches the repository and its stars, read after its facts, for the overview. */
    public void onRepoLicenceAndWatch(long requestId, RepoInfoClient.LicenceAndWatch read) {
        if (isCurrent(requestId)) {
            updateDetails(details -> {
                RepoInfo.Details known =
                        details.withLicence(read.licence()).withWatching(RepoInfo.Watching.read(read.watching()));
                return read.stars().map(known::withStars).orElse(known.withStarsRefused());
            });
        }
    }

    /**
     * The read failed: the overview says the watch state is unknown rather than asking forever, unless the watch popup
     * already read it, and says the stars could not be read, which {@code *} reports.
     */
    public void onRepoLicenceAndWatchFailed(long requestId) {
        if (isCurrent(requestId)) {
            updateDetails(details -> {
                RepoInfo.Details failed = details.withStarsRefused();
                return details.watching().answered() ? failed : failed.withWatching(RepoInfo.Watching.UNKNOWN);
            });
        }
    }

    private void updateDetails(UnaryOperator<RepoInfo.Details> change) {
        if (state.open() != null && state.open().info().orElse(null) instanceof RepoInfo.Details details) {
            setOpen(state.open().withInfo(change.apply(details)));
        }
    }

    public void onGitStatus(long requestId, GitStatus status) {
        if (isCurrent(requestId)) {
            setOpen(state.open().withGit(Optional.of(status)));
            // The stashes are listed before the status when both are read again after a stash or a pop
            if (state.open().work().popup().orElse(null) instanceof RepoPopup.Stashes stashes) {
                setRepoPopup(stashes.withChanges(status.changed() + status.untracked()));
            }
            remotesChanged = false;
            offerTracking();
        }
    }

    /**
     * The files of the clone, the deleted ones among them, so a deletion shows in the tree. The open folders and the
     * cursor stay where they were.
     */
    public void onFiles(long requestId, List<String> paths) {
        onFiles(requestId, FileTree.of(paths).root());
    }

    void onFiles(long requestId, FileTree.Node root) {
        if (isCurrent(requestId)) {
            RepoWork work = state.open().work();
            setOpen(state.open()
                    .withWork(work.withFiles(work.files().withRoot(root))
                            .withRemote(work.remote().replaced())));
        }
    }

    /**
     * The clone's own git config can run a program, so nothing was read from it: on the overview, Enter trusts the
     * folder. The note keeps what was found once Esc dismisses the question, and r asks again.
     */
    public void onUntrusted(long requestId, String message) {
        if (!isCurrent(requestId)) {
            return;
        }
        OpenRepo open = state.open().withNote(Optional.of(Note.refused(message)));
        boolean free = open.running().isEmpty()
                && open.proposed().isEmpty()
                && open.work().section() == Section.OVERVIEW
                && !open.work().detailOpen()
                && open.work().popup().isEmpty();
        setOpen(free ? open.withProposed(Optional.of(RepoOperation.TRUST)) : open);
    }

    public void onRepoFailure(long requestId, String message) {
        if (isCurrent(requestId)) {
            setOpen(state.open().withNote(Optional.of(Note.refused(message))));
        }
    }

    public Effect onOperationDone(OperationResult result) {
        if (!isCurrentAction(result.requestId())) {
            return Effect.NONE;
        }
        OpenRepo open = state.open();
        setOpen(open.withRunning(Optional.empty())
                .withPath(result.path().isPresent() ? result.path() : open.path())
                .withNote(Optional.of(new Note(result.ok(), result.message()))));
        result.path().ifPresent(path -> rememberClone(open.repo(), path));
        // A star changes nothing else: the overview counts it without reading the repository again. Only a list of
        // starred repositories, kept behind the overview, depends on it
        if (result.operation() == RepoOperation.STAR || result.operation() == RepoOperation.UNSTAR) {
            if (!result.ok()) {
                return Effect.NONE;
            }
            boolean starred = result.operation() == RepoOperation.STAR;
            updateDetails(details -> details.stars()
                    .map(stars -> details.withStars(stars.starred(starred)))
                    .orElse(details));
            return state.picker().scope() instanceof RepoScope.Starred ? reloadList() : Effect.NONE;
        }
        Effect reload = Effect.all(
                reloadRepo(result.ok() && result.operation() == RepoOperation.PUSH),
                leavesFiles(result.operation()) ? Effect.NONE : rereadClonePopup());
        // A cleanup deletes one branch after another: the picker comes back with what is left,
        // unless the user went to something else while git ran
        if (result.operation() == RepoOperation.DELETE_BRANCH
                && state.open().path().isPresent()
                && onOverview()
                && state.open().work().popup().isEmpty()) {
            long id = nextId();
            String current = state.open().git().map(GitStatus::branch).orElse("");
            // The pull requests found stay: a deletion changes none of them
            Optional<RepoPopup.Branches> before = deletedFrom;
            deletedFrom = Optional.empty();
            setOpen(state.open()
                    .withWork(state.open()
                            .work()
                            .withPopup(Optional.of(RepoPopup.Branches.reloading(id, current, before)))));
            return Effect.all(
                    reload, new Effect.LoadBranches(id, state.open().path().orElseThrow()));
        }
        return reload;
    }

    /** Whether the operation never touches the working tree, so a file on screen keeps its blame. */
    private static boolean leavesFiles(RepoOperation operation) {
        return operation == RepoOperation.PUSH || operation == RepoOperation.DELETE_BRANCH;
    }

    /** The file or the diff of the clone on screen, read again: the change that just ended may have rewritten it. */
    private Effect rereadClonePopup() {
        Optional<Path> checkout = state.open().path();
        if (checkout.isEmpty()) {
            return Effect.NONE;
        }
        return switch (state.open().work().popup().orElse(null)) {
            case RepoPopup.File file
            when file.commit().isEmpty() -> {
                long id = nextId();
                setRepoPopup(file.rereading(id).withBack(file.back().map(AppModel::outdated)));
                yield new Effect.ReadFile(id, checkout.get(), file.path());
            }
            case RepoPopup.Changes changes -> {
                long id = nextId();
                setRepoPopup(new RepoPopup.Changes(changes.diff().rereading(id)));
                yield new Effect.LoadLocalDiff(id, checkout.get());
            }
            case null, default -> Effect.NONE;
        };
    }

    /**
     * A clone of the open repository already sits in the scanned folder: the overview uses it instead of offering a
     * clone that git would refuse.
     */
    public Effect onFoundClone(long requestId, Path path) {
        if (!isCurrent(requestId) || state.open().path().isPresent()) {
            return Effect.NONE;
        }
        OpenRepo open = state.open();
        setOpen(open.withPath(Optional.of(path))
                .withNote(
                        Optional.of(Note.info("Found a clone of " + open.repo().fullName() + " in " + path))));
        rememberClone(open.repo(), path);
        return reloadRepo();
    }

    /** The list learns of a clone made or found here, so opening the repository again finds it without a new scan. */
    private void rememberClone(RepoRef repo, Path path) {
        Remote origin = new Remote("origin", "https://github.com/" + repo.fullName() + ".git");
        setPicker(state.picker().withRemembered(new LocalClone(repo, path, new Match(origin, repo))));
    }

    /** Enter on a pull request in the list: opens it and asks GitHub for its details. Nothing changes on GitHub. */
    private Effect openPull() {
        OpenRepo open = state.open();
        Optional<WorkItem> selected = open.work().pulls().selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        int number = selected.get().number();
        setOpen(open.withWork(open.work().withPull(Optional.of(PullScreen.opening(number, false)))));
        // A fresh id per opening: a slow read from an earlier opening of the same pull request must not fill this one
        return loadPull(PullScreen.Part.all());
    }

    /** The comments kept for a review live on their screen only: a key that leaves it asks once before they go. */
    private boolean warnsOfPending(DetailScreen detail) {
        if (!(detail instanceof PullScreen pull)
                || pull.pending().isEmpty()
                || pull.note()
                        .filter(note -> note.text().equals(dropsPending(pull)))
                        .isPresent()) {
            return false;
        }
        updatePull(current -> current.withNote(Optional.of(Note.refused(dropsPending(pull)))));
        return true;
    }

    /** The warning Esc gives once before leaving a pull request whose review keeps comments not sent yet. */
    private static String dropsPending(PullScreen pull) {
        int count = pull.pending().size();
        return (count == 1 ? "1 comment" : count + " comments")
                + " of your review not sent: w sends them, Esc again drops them";
    }

    /**
     * Esc closes a proposal first, then the pull request or issue: back to the one J left for it, to its tab, or to the
     * dashboard when it was opened from there.
     */
    private Effect closeDetail() {
        DetailScreen detail = state.open().work().detail().orElseThrow();
        if (detail.proposed().isPresent()) {
            updateDetail(current -> current.withProposed(Optional.empty()));
            return Effect.NONE;
        }
        // The running change is only known to this screen: leaving it would drop its result or apply it elsewhere
        if (detail.running().isPresent()) {
            updateDetail(current -> current.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        if (warnsOfPending(detail)) {
            return Effect.NONE;
        }
        if (detail.back().isPresent()) {
            Effect shown = show(detail.back().get());
            // The stack popup or [ ] left this one: its stack may have changed meanwhile, and its answers were dropped
            if (detail.back().get() instanceof PullScreen back && back.stack().asked()) {
                return new Effect.Batch(List.of(shown, readStack(Optional.empty())));
            }
            return shown;
        }
        if (detail.left().isEmpty() && state.open().work().conversation().isPresent()) {
            return agents.backToConversation(state.open().work().conversation().get());
        }
        if (detail.left().isPresent()) {
            // The repository J or a reference left, as it was: read again, lists and item, as a screen kept behind may
            // have missed answers, and so does the page a reference was opened from
            setOpen(detail.left().get());
            Effect reload = reloadRepo();
            Effect popup = backTo(state.open().work().popup());
            return Effect.all(reload, popup);
        }
        OpenRepo open = state.open();
        RepoWork work = open.work().withPull(Optional.empty()).withIssue(Optional.empty());
        // A pull request the security popup opened goes back to the tab the popup was opened over, the popup on it
        if (work.popup().orElse(null) instanceof SecurityPopup security
                && security.choices().over().isPresent()) {
            work = work.withSection(security.choices().over().get());
        }
        setOpen(open.withWork(work));
        if (detail.fromDashboard()) {
            state = new AppState(
                    state.home(),
                    state.home(),
                    state.open(),
                    state.picker(),
                    state.dashboard(),
                    state.inbox(),
                    state.feed(),
                    state.search(),
                    KeyHelp.CLOSED);
        }
        return Effect.NONE;
    }

    /**
     * The key m: the merge popup, with every merge the pull request accepts now and the methods its repository allows.
     * When there is none, the reason instead.
     */
    private Effect proposeMerge() {
        OpenRepo open = state.open();
        if (open.work().pull().isEmpty()) {
            return Effect.NONE;
        }
        if (detailBusy(open)) {
            updatePull(pull -> pull.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        Optional<PullDetail> detail = open.work().pull().get().detail();
        if (detail.filter(value -> value.pull().stack().isPresent()).isPresent()) {
            return proposeStackMerge();
        }
        Optional<String> refusal = PullPlan.mergeRefusal(detail);
        if (refusal.isPresent()) {
            updatePull(pull -> pull.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        List<MergeChoice> choices = PullPlan.mergeChoices(detail.orElseThrow());
        String headSha = detail.orElseThrow().pull().headSha();
        updatePull(pull -> pull.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withPopup(Optional.of(PullPopup.Merge.of(choices, headSha))));
        return Effect.NONE;
    }

    /**
     * The key m on a stacked pull request: the methods the repository allows, read with the stack the merge takes
     * along. GitHub supports neither admin merge nor auto-merge for a stack, so neither is offered.
     */
    private Effect proposeStackMerge() {
        PullScreen pull = state.open().work().pull().orElseThrow();
        Optional<String> refusal = PullPlan.stackMergeRefusal(pull.detail())
                .or(() -> stackMerge
                        .filter(merge -> !merge.done())
                        .map(merge -> "Stack #" + merge.stack() + " is still merging: wait for its result"));
        if (refusal.isPresent()) {
            updatePull(current ->
                    current.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        PullRequest head = pull.head().orElseThrow();
        updatePull(current -> current.withNote(Optional.empty())
                .withPopup(Optional.of(new PullPopup.StackMerge(head.settings().methods(), 0, head.headSha(), false))));
        // Always read again: the merge must name what is unmerged below it now
        return readStack(Optional.empty());
    }

    /**
     * The stack merge popup: the arrows choose a method, Enter asks the question that names every pull request the merge
     * takes, and a second Enter merges. Esc goes back from the question, then closes.
     */
    private Effect stackMergeCommand(PullPopup.StackMerge merge, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(merge.moved(-1));
            case MOVE_DOWN -> setPopup(merge.moved(1));
            case HOME -> setPopup(merge.moved(-FAR));
            case END -> setPopup(merge.moved(FAR));
            case CLOSE_OVERLAY ->
                setPopup(merge.confirming() ? Optional.of(merge.confirming(false)) : Optional.empty());
            case OPEN -> {
                if (merge.chosen().isEmpty() || stackTaken().isEmpty()) {
                    yield Effect.NONE;
                }
                yield merge.confirming()
                        ? startStackMerge(merge.chosen().get(), merge.headSha())
                        : setPopup(merge.confirming(true));
            }
            default -> Effect.NONE;
        };
    }

    /** What a merge of the pull request on screen takes, bottom first, once its stack is read; empty before. */
    private Optional<List<Integer>> stackTaken() {
        PullScreen pull = state.open().work().pull().orElseThrow();
        return stackRead()
                .filter(_ -> pull.stack().current().isPresent())
                .map(stack -> stack.mergedWith(pull.number()).stream()
                        .map(Stack.Pull::number)
                        .toList())
                .filter(numbers -> !numbers.isEmpty());
    }

    private Effect startStackMerge(MergeMethod method, String shownSha) {
        OpenRepo open = state.open();
        PullScreen pull = open.work().pull().orElseThrow();
        Optional<String> refusal = PullPlan.stackMergeRefusal(pull.detail())
                .or(() -> pull.detail()
                        .filter(detail -> !detail.pull().headSha().equals(shownSha))
                        .map(detail -> "New commits arrived on #" + pull.number() + ": press m to look again"))
                .or(() -> stackMerge
                        .filter(merge -> !merge.done())
                        .map(merge -> "Stack #" + merge.stack() + " is still merging: wait for its result"));
        if (refusal.isPresent()) {
            updatePull(
                    current -> current.withPopup(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        StackPlace place = pull.head().orElseThrow().stack().orElseThrow();
        long id = nextId();
        stackMerge = Optional.of(StackMerge.started(
                id, open.repo(), pull.number(), place.stack(), stackTaken().orElseThrow(), place.base(), method));
        updatePull(current -> current.withPopup(Optional.empty()).withNote(Optional.empty()));
        return new Effect.MergeStack(id, open.repo(), pull.number(), shownSha, method);
    }

    /**
     * GitHub's answer for the stack merge: a pending one is asked again later, off the UI thread; a final one reads
     * again what it changed, the lists and the pull request on screen with its stack, if the user is still in that
     * repository. An answer for another merge is dropped.
     */
    public Effect onStackMerge(long requestId, AsyncMerge answer) {
        Optional<StackMerge> asked = stackMerge.filter(merge -> merge.requestId() == requestId);
        if (asked.isEmpty()) {
            return Effect.NONE;
        }
        StackMerge merge = asked.get().answered(answer);
        stackMerge = Optional.of(merge);
        if (!merge.done()) {
            Duration delay = merge.polls() <= STACK_POLLS_SOON ? STACK_POLL : STACK_POLL_LATER;
            return new Effect.PollStackMerge(
                    requestId, merge.repo(), merge.number(), answer.uuid().orElseThrow(), delay);
        }
        return stackMergeEnded(merge);
    }

    /** The stack merge could not be asked for: it says why, and that nothing was merged. */
    public Effect onStackMergeFailure(long requestId, String message) {
        Optional<StackMerge> asked = stackMerge.filter(merge -> merge.requestId() == requestId);
        if (asked.isEmpty()) {
            return Effect.NONE;
        }
        StackMerge merge = asked.get().failed(message);
        stackMerge = Optional.of(merge);
        return stackMergeEnded(merge);
    }

    /** GitHub did not say where the merge stands: it goes on there, so it is asked again before it counts as lost. */
    public Effect onStackPollFailure(Effect.PollStackMerge poll, String message) {
        Optional<StackMerge> asked = stackMerge.filter(merge -> merge.requestId() == poll.requestId());
        if (asked.isEmpty()) {
            return Effect.NONE;
        }
        StackMerge merge = asked.get().missed();
        if (!merge.followed()) {
            return onStackMergeFailure(poll.requestId(), message);
        }
        stackMerge = Optional.of(merge);
        return new Effect.PollStackMerge(poll.requestId(), poll.repo(), poll.number(), poll.uuid(), STACK_POLL_LATER);
    }

    /**
     * What a finished stack merge changed. Merged, its pull requests leave the dashboard and the open lists at once;
     * merged, queued or lost track of, everything it may have touched is read again; refused, the head and the checks of
     * the pull request on screen say why.
     */
    private Effect stackMergeEnded(StackMerge merge) {
        Predicate<WorkItem> taken =
                item -> merge.pulls().contains(item.number()) && item.repo().equals(merge.repo());
        if (merge.status() == AsyncMerge.Status.MERGED) {
            setDashboard(state.dashboard().withoutItems(taken));
            showInSearch(taken, item -> item.withState(WorkItem.State.MERGED));
        }
        // The repositories of a profile's owner replace the open repository with none
        if (state.open() == null || !state.open().repo().equals(merge.repo())) {
            return Effect.NONE;
        }
        return switch (merge.status()) {
            case MERGED -> {
                OpenRepo open = state.open();
                setOpen(open.withWork(shutIn(open.work(), taken.negate(), WorkItem.State.MERGED)));
                yield rereadAfterStackMerge();
            }
            case ENQUEUED, EXPIRED -> rereadAfterStackMerge();
            case FAILED, UNAVAILABLE ->
                state.open()
                        .work()
                        .pull()
                        .filter(pull -> pull.number() == merge.number())
                        .map(_ -> loadPull(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.CHECKS)))
                        .orElse(Effect.NONE);
            case PENDING -> Effect.NONE;
        };
    }

    /** After a merge: the lists of its repository, and the pull request on screen with its stack, when they show it. */
    private Effect rereadAfterStackMerge() {
        List<Effect> effects = new ArrayList<>(List.of(loadWork()));
        Optional<PullScreen> pull = state.open().work().pull();
        if (pull.isPresent()) {
            effects.add(loadPull(PullScreen.Part.all()));
            stackMerge
                    .filter(merge -> merge.status() == AsyncMerge.Status.MERGED)
                    .ifPresent(merge -> offerCleanUp(merge.number()));
            if (pull.get().stack().asked()) {
                effects.add(readStack(Optional.empty()));
            }
        }
        return new Effect.Batch(effects);
    }

    /** The merge popup is its own confirmation: Enter starts the merge under the cursor, checked again first. */
    private Effect mergeCommand(PullPopup.Merge merge, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(merge.moved(-1));
            case MOVE_DOWN -> setPopup(merge.moved(1));
            case HOME -> setPopup(merge.moved(-FAR));
            case END -> setPopup(merge.moved(FAR));
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case OPEN ->
                merge.chosen()
                        .map(choice -> startMerge(choice, merge.headSha()))
                        .orElseGet(() -> setPopup(Optional.empty()));
            default -> Effect.NONE;
        };
    }

    /** The next answer for the head of #{@code number}, just merged and on screen, offers what it leaves behind. */
    private void offerCleanUp(int number) {
        headAfterMerge = state.open()
                .work()
                .pull()
                .filter(pull -> pull.number() == number)
                .map(pull -> pull.loading().getOrDefault(PullScreen.Part.HEAD, 0L))
                .orElse(0L);
    }

    /** What the merge leaves behind, unless the user left the pull request or opened something over it meanwhile. */
    private void openCleanUp(PullRequest head) {
        AppState shown = state();
        Optional<PullScreen> pull = Optional.ofNullable(shown.open())
                .flatMap(open -> open.work().pull())
                .filter(screen -> screen.head().filter(head::equals).isPresent()
                        && screen.proposed().isEmpty()
                        && screen.popup().isEmpty());
        if (pull.isEmpty()
                || head.state() != WorkItem.State.MERGED
                || shown.screen() != Screen.REPOSITORY
                || profiles.page != null
                || shown.overlaid()
                || detailBusy(shown.open())) {
            return;
        }
        Optional<String> branch = PullPlan.deleteBranchOffer(pull.get().detail())
                ? Optional.of(PullPlan.branchName(head))
                : Optional.empty();
        PullPopup.CleanUp.of(branch, agents.removableSessions(shown.open().repo(), head))
                .ifPresent(this::setPopup);
    }

    /** The popup is its own confirmation: Enter deletes what is ticked, by the rules of b and of the agents screen. */
    private Effect cleanUpCommand(PullPopup.CleanUp cleanUp, Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(cleanUp.moved(-1));
            case MOVE_DOWN -> setPopup(cleanUp.moved(1));
            case HOME -> setPopup(cleanUp.moved(-FAR));
            case END -> setPopup(cleanUp.moved(FAR));
            case MARK -> setPopup(cleanUp.toggled());
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case OPEN -> cleanUp(cleanUp);
            default -> Effect.NONE;
        };
    }

    private Effect cleanUp(PullPopup.CleanUp chosen) {
        setPopup(Optional.empty());
        OpenRepo open = state.open();
        int number = open.work().pull().orElseThrow().number();
        Effect branch = chosen.branchTicked() ? startPull(PullOperation.DELETE_BRANCH) : Effect.NONE;
        long request = branch instanceof Effect.RunPull run ? run.requestId() : 0;
        // Refused before it was sent: the note already says why
        Optional<Note> refused = chosen.branchTicked() && request == 0
                ? state.open().work().pull().flatMap(PullScreen::note)
                : Optional.empty();
        cleanedUp = Optional.of(new CleanedUp(open.repo(), number, request, refused, Optional.empty()));
        List<AgentQuestion> sessions = chosen.sessionsTicked();
        if (sessions.isEmpty()) {
            return branch;
        }
        if (!chosen.branchTicked()) {
            updatePull(pull -> pull.withNote(Optional.of(Note.info("Removing the agent sessions"))));
        }
        return Effect.all(branch, agents.removeAfterMerge(sessions, chosen.worktreeTicked()));
    }

    private void branchCleanedUp(PullActionResult result) {
        if (cleanedUp.filter(done -> done.branchRequest() == result.requestId()).isPresent()) {
            Note outcome = new Note(result.ok(), result.message());
            cleanedUp = cleanedUp.map(done -> new CleanedUp(
                    done.repo(), done.number(), done.branchRequest(), Optional.of(outcome), done.sessions()));
            noteCleanedUp();
        }
    }

    private void sessionsCleanedUp(Note outcome) {
        cleanedUp = cleanedUp.map(done ->
                new CleanedUp(done.repo(), done.number(), done.branchRequest(), done.branch(), Optional.of(outcome)));
        noteCleanedUp();
    }

    /** Both outcomes on one line. A deletion still under way keeps its place: its answer comes back here. */
    private void noteCleanedUp() {
        CleanedUp done = cleanedUp.orElse(null);
        if (done == null || state.open() == null || !state.open().repo().equals(done.repo())) {
            return;
        }
        List<Note> notes = Stream.of(done.branch(), done.sessions())
                .flatMap(Optional::stream)
                .toList();
        Note both = notes.size() == 1
                ? notes.getFirst()
                : new Note(
                        notes.stream().allMatch(Note::ok),
                        notes.stream().map(Note::text).collect(Collectors.joining(" · ")));
        updatePullNumbered(done.number(), pull -> pull.running().isPresent() ? pull : pull.withNote(Optional.of(both)));
    }

    private Effect startMerge(MergeChoice choice, String shownSha) {
        OpenRepo open = state.open();
        PullScreen pull = open.work().pull().orElseThrow();
        Optional<String> refusal = PullPlan.refusal(
                        pull.detail(), choice.operation(), state.picker().login())
                .or(() -> pull.detail()
                        .filter(detail -> !detail.pull().headSha().equals(shownSha))
                        .map(detail -> "New commits arrived on #" + pull.number() + ": press m to look again"));
        if (refusal.isPresent()) {
            updatePull(
                    current -> current.withPopup(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        long id = nextId();
        setOpen(open.withAction(id));
        updatePull(current -> current.withProposed(Optional.empty())
                .withPopup(Optional.empty())
                .withRunning(Optional.of(choice.operation()))
                .withNote(Optional.empty()));
        // The head sha the user was shown: GitHub refuses the merge if a newer commit has arrived since
        return new Effect.RunPull(id, choice.operation(), open.repo(), pull.number(), shownSha, choice.change());
    }

    /** Waits for Enter. A change GitHub would refuse is refused here, with the reason. */
    private Effect proposePull(PullOperation operation) {
        OpenRepo open = state.open();
        if (open.work().pull().isEmpty()) {
            return Effect.NONE;
        }
        if (detailBusy(open)) {
            updatePull(pull -> pull.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        Optional<String> refusal = pullRefusal(open, operation);
        // Another proposal drops a rename or label change waiting behind the confirm line, so Esc does not bring it
        // back
        boolean edit = operation.edit();
        updatePull(pull -> {
            PullScreen kept = edit ? pull : pull.withPopup(Optional.empty());
            return refusal.isPresent()
                    ? kept.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get())))
                    : kept.withProposed(Optional.of(operation)).withNote(Optional.empty());
        });
        return Effect.NONE;
    }

    /** Why {@code operation} must wait on the open pull request: a check-out depends on the clone too. */
    private Optional<String> pullRefusal(OpenRepo open, PullOperation operation) {
        PullScreen pull = open.work().pull().orElseThrow();
        if (operation == PullOperation.COMMENT
                && pull.popup().orElse(null) instanceof PullPopup.Compose compose
                && compose.followUp()
                && pull.head()
                        .filter(head -> head.state() != WorkItem.State.OPEN
                                || !CopilotTarget.worksOn(head.author(), head.assignees()))
                        .isPresent()) {
            return Optional.of("Only an open pull request by Copilot cloud can receive this request");
        }
        return PullPlan.refusal(pull.detail(), operation, state.picker().login())
                .or(() -> operation == PullOperation.CHECK_OUT
                        ? RepoPlan.checkOutRefusal(open, pull.head().orElseThrow())
                        : Optional.empty());
    }

    /** Enter confirms a proposal on the pull request. The change is checked again, since GitHub may have moved on. */
    private Effect confirmPull() {
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (pull.proposed().isPresent()) {
            return startPull(pull.proposed().get());
        }
        return readRow(pull);
    }

    /** Without a proposal, Enter reads the description or the comment under the cursor in full. */
    private Effect readRow(DetailScreen detail) {
        List<Comment> rows = detail.conversation();
        if (rows.isEmpty()) {
            return Effect.NONE;
        }
        int row = detail.clampedCursor();
        return setReader(Optional.of(new AppState.Reader(rows.get(row), 0, detail.isDescription(row))));
    }

    private Effect startPull(PullOperation operation) {
        OpenRepo open = state.open();
        PullScreen pull = open.work().pull().orElseThrow();
        Optional<String> refusal = pullRefusal(open, operation);
        if (refusal.isPresent()) {
            updatePull(current ->
                    current.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        Optional<PullChange> change = pull.change();
        boolean edit = operation.edit();
        if (edit && change.isEmpty()) {
            updatePull(current -> current.withProposed(Optional.empty())
                    .withPopup(Optional.empty())
                    .withNote(Optional.of(Note.refused("Nothing to change"))));
            return Effect.NONE;
        }
        long id = nextId();
        setOpen(open.withAction(id));
        updatePull(current -> current.withProposed(Optional.empty())
                .withPopup(keptWhileRunning(current, operation))
                .withRunning(Optional.of(operation))
                .withNote(Optional.empty()));
        if (operation == PullOperation.CHECK_OUT) {
            PullCheckout checkout =
                    RepoPlan.checkOut(open, pull.head().orElseThrow()).orElseThrow();
            return new Effect.CheckOutPull(id, open.path().orElseThrow(), checkout);
        }
        // The head sha the user was shown: GitHub refuses the merge if a newer commit has arrived since
        String headSha = pull.detail().orElseThrow().pull().headSha();
        return new Effect.RunPull(id, operation, open.repo(), pull.number(), headSha, edit ? change : Optional.empty());
    }

    /**
     * Applies every part of the open pull request at once, unless a newer request replaced them or another one is
     * open. Each part below does the same for itself.
     */
    public void onPullDetail(long requestId, PullDetail detail) {
        updatePullPart(detail.pull().number(), pull ->
                (PullScreen) onSameComment(requestId, pull, pull.withDetail(requestId, detail)));
    }

    public Effect onPullHead(long requestId, PullRequest head) {
        Optional<HeadRead> read = Optional.ofNullable(headReads.remove(requestId));
        updatePullPart(head.number(), pull -> pull.withHead(requestId, head));
        if (requestId == headAfterMerge) {
            headAfterMerge = 0;
            openCleanUp(head);
        }
        read.filter(asked -> !replaced(state.open().work().pull().flatMap(PullScreen::head), head, PullRequest::number))
                .ifPresent(asked -> followOnDashboard(
                        asked,
                        shownItem(asked.repo(), head),
                        head.state(),
                        head.reviewRequests(),
                        item -> item.withShown(head.title(), head.draft(), head.labels(), head.labelColors())
                                .withAssignees(head.assignees())));
        return askMentions();
    }

    /** Whether the screen shows another read of the same item than {@code head}: a newer one came first. */
    private static <T> boolean replaced(Optional<T> shown, T head, ToIntFunction<T> number) {
        return shown.filter(other -> other != head && number.applyAsInt(other) == number.applyAsInt(head))
                .isPresent();
    }

    /**
     * The dashboard after a fresh read of an item's head, even one that answers once its screen was left: GitHub's search
     * behind the dashboard takes a while to see what the change did.
     */
    private void followOnDashboard(
            HeadRead read,
            WorkItem item,
            WorkItem.State now,
            List<String> reviewRequests,
            UnaryOperator<WorkItem> shown) {
        read.before().ifPresent(before -> {
            if (before.state() == WorkItem.State.CLOSED && now == WorkItem.State.OPEN) {
                reopenedOnDashboard(item, reviewRequests);
            }
            movedOnDashboard(read.repo(), item.number(), before.assignees(), item.assignees());
            askedOnDashboard(read.repo(), item.number(), before.reviewRequests(), reviewRequests);
        });
        Predicate<WorkItem> same =
                row -> row.number() == item.number() && row.repo().equals(read.repo());
        setDashboard(state.dashboard().withRelabelled(row -> same.test(row) ? shown.apply(row) : row));
        showInSearch(same, row -> shown.apply(row).withState(now));
    }

    /**
     * A head being read again, and what the screen showed of it before: what changed moves the item on the dashboard once
     * the answer comes, whatever screen is shown by then.
     */
    private record HeadRead(RepoRef repo, Optional<Shown> before) {

        record Shown(WorkItem.State state, List<String> assignees, List<String> reviewRequests) {}
    }

    /**
     * A reopened item goes back to the tiles its close took it off, as GitHub's search will list it: the user's own pull
     * requests, those assigned to the user, and those waiting for the user's review.
     */
    private void reopenedOnDashboard(WorkItem item, List<String> reviewRequests) {
        state.picker().login().ifPresent(login -> {
            Dashboard dashboard = state.dashboard();
            if (item.kind() == WorkItem.Kind.PULL_REQUEST && login.equalsIgnoreCase(item.author())) {
                dashboard = dashboard.withOpened(item);
            }
            if (item.assigned(login)) {
                dashboard = dashboard.withAssigned(item, true);
            }
            if (reviewRequests.stream().anyMatch(login::equalsIgnoreCase)) {
                dashboard = dashboard.withRequested(item, true);
            }
            setDashboard(dashboard);
        });
    }

    /** The open pull request as a row: the one the list holds, for the times it knows, or one made from its head. */
    private WorkItem shownItem(RepoRef repo, PullRequest head) {
        return listedRow(repo, head.number(), head.assignees())
                .orElseGet(() -> new WorkItem(
                        WorkItem.Kind.PULL_REQUEST,
                        repo,
                        head.number(),
                        head.title(),
                        head.author(),
                        WorkItem.State.OPEN,
                        head.draft(),
                        Optional.of(head.head()),
                        head.labels(),
                        now(),
                        head.url(),
                        head.labelColors(),
                        false,
                        Family.NONE,
                        head.assignees()));
    }

    private WorkItem shownItem(RepoRef repo, Issue head) {
        return listedRow(repo, head.number(), head.assignees())
                .orElseGet(() -> new WorkItem(
                        WorkItem.Kind.ISSUE,
                        repo,
                        head.number(),
                        head.title(),
                        head.author(),
                        WorkItem.State.OPEN,
                        false,
                        Optional.empty(),
                        head.labels(),
                        now(),
                        head.url(),
                        head.labelColors(),
                        false,
                        Family.NONE,
                        head.assignees(),
                        head.createdAt()));
    }

    private Optional<WorkItem> listedRow(RepoRef repo, int number, List<String> assignees) {
        return listedRows()
                .filter(item -> item.number() == number && item.repo().equals(repo))
                .findFirst()
                .map(item -> item.withState(WorkItem.State.OPEN).withAssignees(assignees));
    }

    /**
     * The user's place in the assigned tile follows a fresh read of an item, as i and u move it: I changes
     * the assignees, and GitHub's search behind the dashboard takes a while to see it.
     */
    private void movedOnDashboard(RepoRef repo, int number, List<String> before, List<String> now) {
        state.picker().login().ifPresent(login -> {
            boolean assigned = now.stream().anyMatch(login::equalsIgnoreCase);
            if (assigned != before.stream().anyMatch(login::equalsIgnoreCase)) {
                setDashboard(changedOnDashboard(
                        state.dashboard(), repo, number, assigned ? PullOperation.ASSIGN : PullOperation.UNASSIGN));
            }
        });
    }

    /** The review tile follows a fresh read of a pull request, once Q asked the user or stopped asking. */
    private void askedOnDashboard(RepoRef repo, int number, List<String> before, List<String> now) {
        state.picker().login().ifPresent(login -> {
            boolean asked = now.stream().anyMatch(login::equalsIgnoreCase);
            if (asked == before.stream().anyMatch(login::equalsIgnoreCase)) {
                return;
            }
            // A pull request no tile shows yet joins with its row of the repository's list
            Stream.concat(
                            Arrays.stream(Dashboard.Group.values())
                                    .flatMap(group -> state.dashboard().allRows(group).stream()),
                            state.open().work().pulls().allRows().stream())
                    .filter(item -> item.number() == number && item.repo().equals(repo))
                    .findFirst()
                    .ifPresent(item -> setDashboard(state.dashboard().withRequested(item, asked)));
        });
    }

    public Effect onPullReviews(long requestId, int number, List<Review> reviews) {
        updatePullPart(
                number, pull -> (PullScreen) onSameComment(requestId, pull, pull.withReviews(requestId, reviews)));
        return askMentions();
    }

    public Effect onPullComments(long requestId, int number, List<Comment> comments) {
        updatePullPart(
                number, pull -> (PullScreen) onSameComment(requestId, pull, pull.withComments(requestId, comments)));
        return askMentions();
    }

    /**
     * Comments read again keep the cursor on the comment it was on: a newer comment above it would otherwise move it
     * to another, which R, H or + would then act on.
     */
    private DetailScreen onSameComment(long requestId, DetailScreen before, DetailScreen after) {
        int row = before.clampedCursor();
        List<Comment> shown = before.conversation();
        if (after == before || requestId == postedCommentRead || shown.isEmpty() || before.isDescription(row)) {
            return after;
        }
        Comment chosen = shown.get(row);
        List<Comment> rows = after.conversation();
        for (int index = 0; index < rows.size(); index++) {
            if (sameComment(chosen, rows.get(index)) && !after.isDescription(index)) {
                return index == after.clampedCursor() ? after : after.withCursor(index);
            }
        }
        return after;
    }

    /** Whether two rows are one comment: by REST id, or by GraphQL id for a review's text, which has no REST id. */
    private static boolean sameComment(Comment chosen, Comment row) {
        if (chosen.id() != 0) {
            return row.id() == chosen.id();
        }
        return !chosen.nodeId().isBlank() && row.nodeId().equals(chosen.nodeId());
    }

    public void onPullLinked(long requestId, int number, List<Linked> linked) {
        updatePullPart(number, pull -> pull.withLinked(requestId, linked));
        fillLinks();
    }

    public void onPullChecks(long requestId, int number, PullDetail.Checks checks) {
        updatePullPart(number, pull -> {
            PullScreen next = pull.withChecks(requestId, checks);
            if (next == pull || !(pull.popup().orElse(null) instanceof PullPopup.Checks popup)) {
                return next;
            }
            List<Check> before = pull.checks().map(PullDetail.Checks::items).orElse(List.of());
            return next.withPopup(Optional.of(popup.following(before, checks.items())));
        });
    }

    public void onPullEvents(long requestId, int number, List<TimelineEvent> events) {
        updatePullPart(number, pull -> pull.withEvents(requestId, events));
    }

    /** The pull request itself could not be read. */
    public Effect onPullFailure(long requestId, int number, String message) {
        return onPullFailure(requestId, number, PullScreen.Part.HEAD, message);
    }

    public Effect onPullFailure(long requestId, int number, PullScreen.Part part, String message) {
        if (part == PullScreen.Part.HEAD) {
            headReads.remove(requestId);
        }
        updatePullPart(number, pull -> pull.withFailure(requestId, part, message));
        fillLinks();
        return askMentions();
    }

    /**
     * Shows the outcome of a change, then reads again only what it changed, so the rest stays on screen: the assignees
     * after an assignment, the reviews after an approval, the pull request lists after a merge or a close. A refused
     * change reads the head and its checks, since a new commit is the usual reason. The dashboard follows at once: a
     * merged or closed pull request leaves it, and an assigned one moves to the assigned tile.
     */
    public Effect onPullActionDone(PullActionResult result) {
        if (!isCurrentAction(result.requestId())) {
            return Effect.NONE;
        }
        countAuthorsAgain();
        boolean followUp = result.operation() == PullOperation.COMMENT
                && state.open().work().pull().flatMap(PullScreen::popup).orElse(null)
                        instanceof PullPopup.Compose compose
                && compose.followUp();
        updatePullNumbered(result.number(), pull -> (PullScreen) commented(
                pull.withRunning(Optional.empty()).withNote(Optional.of(new Note(result.ok(), result.message()))),
                result));
        if (result.ok()) {
            RepoRef repo = state.open().repo();
            showAssignment(
                    item -> item.number() == result.number() && item.repo().equals(repo), result.operation());
            if (leavesTheLists(result.operation())) {
                shutInLists(result.number(), result.operation());
            }
            if (result.operation() != PullOperation.WITHDRAW_REVIEW || approvalWithdrawn(result.number())) {
                setDashboard(changedOnDashboard(state.dashboard(), repo, result.number(), result.operation()));
            }
        }
        if (result.operation() == PullOperation.DELETE_BRANCH) {
            branchCleanedUp(result);
        }
        // The overview shows the branch checked out. A failure may come after the switch, so it reads the clone too
        if (result.operation() == PullOperation.CHECK_OUT) {
            return reloadRepo();
        }
        // The relationships stay open, without the change, whether it worked or not
        if (result.operation() == PullOperation.RELATE) {
            updatePullNumbered(
                    result.number(),
                    pull -> pull.popup()
                            .filter(PullPopup.Relations.class::isInstance)
                            .map(relations -> pull.withPopup(
                                    Optional.of(((PullPopup.Relations) relations).withChange(Optional.empty()))))
                            .orElse(pull));
        }
        if (!result.ok()) {
            return loadPull(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.CHECKS));
        }
        Effect read = readAfter(result);
        if (result.operation() == PullOperation.MERGE || result.operation() == PullOperation.ADMIN_MERGE) {
            offerCleanUp(result.number());
        }
        return Effect.all(read, stackAfter(result.operation()), followUp ? agents.checkAgents() : Effect.NONE);
    }

    /** What a change made on the open pull request, read again: only the parts it touched, so the rest stays on screen. */
    private Effect readAfter(PullActionResult result) {
        return switch (result.operation()) {
            case ASSIGN, UNASSIGN -> loadPull(EnumSet.of(PullScreen.Part.HEAD));
            // The lists keep each item's assignees, which the assignee picker starts from
            case REASSIGN -> new Effect.Batch(List.of(loadPull(EnumSet.of(PullScreen.Part.HEAD)), loadPullList()));
            // The head lists who is asked to review
            case REQUEST_REVIEWS -> loadPull(EnumSet.of(PullScreen.Part.HEAD));
            case COMMENT -> postedCommentRead(loadPull(EnumSet.of(PullScreen.Part.COMMENTS)));
            case EDIT_COMMENT, HIDE_COMMENT, UNHIDE_COMMENT, DELETE_COMMENT ->
                loadPull(EnumSet.of(PullScreen.Part.COMMENTS));
            // The lists show the review decision
            case APPROVE, WITHDRAW_REVIEW ->
                new Effect.Batch(
                        List.of(loadPull(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.REVIEWS)), loadPullList()));
            // The lists show titles and labels too
            case AUTO_MERGE, DISABLE_AUTO_MERGE -> loadPull(EnumSet.of(PullScreen.Part.HEAD));
            // The lists mark a draft with its own symbol
            case MARK_READY, CONVERT_TO_DRAFT ->
                new Effect.Batch(List.of(loadPull(EnumSet.of(PullScreen.Part.HEAD)), loadPullList()));
            // Everything compared with the base: the head's merge state and conflicts, the checks, read with the new
            // base, and the issues it closes, which GitHub links only into the default branch. The diff and the commits
            // are read each time they open, so none is kept from the old base
            case CHANGE_BASE ->
                loadPull(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.CHECKS, PullScreen.Part.LINKED));
            // A new head commit: its checks start again, on its row too, and GitHub works out the merge state anew
            case UPDATE_BRANCH ->
                new Effect.Batch(
                        List.of(loadPull(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.CHECKS)), loadPullList()));
            // Read again above, whether it worked or not
            case CHECK_OUT -> Effect.NONE;
            case LINK_BRANCH, SWITCH_BRANCH -> throw new IllegalStateException("Only an issue has linked branches");
            // The head says the branch is gone, so b is no longer offered
            case DELETE_BRANCH -> loadPull(EnumSet.of(PullScreen.Part.HEAD));
            // The merged pull request stays as it is: the new one is listed in the pull requests tab, and joins the
            // user's tile now rather than when GitHub's search catches up
            case REVERT -> {
                result.reverted().ifPresent(this::showReverted);
                // GitHub adds the new pull request's mention to the timeline a moment after it opens it
                yield new Effect.Batch(List.of(
                        loadPullLater(EnumSet.of(PullScreen.Part.EVENTS, PullScreen.Part.LINKED)), loadPullList()));
            }
            // The request shows at once, among the reviewers and in the timeline. Copilot takes minutes to review: r
            // reads its review once it is there
            case COPILOT_REVIEW -> loadPull(EnumSet.of(PullScreen.Part.HEAD));
            // The reactions show under the description, each comment and each review
            case REACT -> loadPull(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.COMMENTS, PullScreen.Part.REVIEWS));
            // The approved runs leave the list of runs waiting; their checks show once GitHub starts them
            case APPROVE_RUNS, RERUN_CHECK -> loadChecksLater();
            // The issues it closes are read again: the popup shows the change once GitHub lists it
            case RELATE -> loadPull(EnumSet.of(PullScreen.Part.LINKED));
            // Only an issue is pinned or transferred
            case TRANSFER, PIN, UNPIN -> Effect.NONE;
            // The head says whether the conversation is locked, so z offers the other change
            case LOCK, UNLOCK -> loadPull(EnumSet.of(PullScreen.Part.HEAD));
            // The head says whether the user is subscribed, so W offers the other change
            case SUBSCRIBE, UNSUBSCRIBE -> loadPull(EnumSet.of(PullScreen.Part.HEAD));
            // A merge may close issues
            case MERGE, ADMIN_MERGE ->
                new Effect.Batch(List.of(loadPull(EnumSet.of(PullScreen.Part.HEAD)), loadWork()));
            case CLOSE, CLOSE_NOT_PLANNED, REOPEN, RENAME, RELABEL, EDIT_BODY ->
                new Effect.Batch(List.of(loadPull(EnumSet.of(PullScreen.Part.HEAD)), loadPullList()));
        };
    }

    /**
     * The stack shows the title, the state and the head of each of its pull requests: it is read again after a change of
     * one, when it was read already, and so is the list of stacks the pull request was opened from.
     */
    private Effect stackAfter(PullOperation operation) {
        boolean shown = switch (operation) {
            case CLOSE, CLOSE_NOT_PLANNED, REOPEN, MARK_READY, CONVERT_TO_DRAFT, RENAME, UPDATE_BRANCH, CHANGE_BASE ->
                true;
            default -> false;
        };
        if (!shown) {
            return Effect.NONE;
        }
        Effect stack = state.open()
                .work()
                .pull()
                .filter(pull -> pull.stack().asked())
                .map(_ -> readStack(Optional.empty()))
                .orElse(Effect.NONE);
        Effect stacks = state.open().work().popup().orElse(null) instanceof RepoPopup.Stacks list
                ? readStacks(list)
                : Effect.NONE;
        return Effect.all(stack, stacks);
    }

    /**
     * Whether a comment is being posted: another popup would take the place of its composer, and the text would be lost
     * if GitHub refused it. The note says to wait.
     */
    private boolean waitsForComment() {
        PullScreen pull = state.open().work().pull().orElseThrow();
        if (pull.running().isEmpty() || !(pull.popup().orElse(null) instanceof PullPopup.Compose)) {
            return false;
        }
        updatePull(current -> current.withNote(Optional.of(Note.refused(WAIT))));
        return true;
    }

    /**
     * A comment's composer stays, hidden, while the comment is posted: a refused comment comes back with its text, and
     * a posted one closes it. Any other editor closes when its change starts.
     */
    private static Optional<PullPopup> keptWhileRunning(DetailScreen detail, PullOperation operation) {
        if (operation == PullOperation.APPROVE_RUNS || operation == PullOperation.RERUN_CHECK) {
            // The checks stay on screen, so the approved runs or the re-run check can be watched as they start
            return detail.popup()
                    .filter(PullPopup.Checks.class::isInstance)
                    .map(checks -> ((PullPopup.Checks) checks).withChange(Optional.empty()));
        }
        if (operation == PullOperation.RELATE) {
            // The relationships stay on screen, so the list shows the change once GitHub lists it again. The change
            // stays too, so its answer knows whether the issue was closed as a duplicate.
            return detail.popup()
                    .filter(PullPopup.Relations.class::isInstance)
                    .map(PullPopup.Relations.class::cast)
                    .map(relations -> relations.withAdd(Optional.empty()).withChange(relations.change()));
        }
        return operation == PullOperation.COMMENT
                ? detail.popup().filter(PullPopup.Compose.class::isInstance)
                : Optional.empty();
    }

    /** After a posted comment: the composer closes, and the cursor goes to the newest comment, below the description. */
    private static DetailScreen commented(DetailScreen detail, PullActionResult result) {
        if (!result.ok() || result.operation() != PullOperation.COMMENT) {
            return detail;
        }
        return detail.withPopup(Optional.empty()).withCursor(1);
    }

    /** A merge or a close takes the pull request off the dashboard; an approval, a rename or new labels do not. */
    private static boolean leavesTheLists(PullOperation operation) {
        return switch (operation) {
            case TRANSFER, MERGE, ADMIN_MERGE, CLOSE, CLOSE_NOT_PLANNED -> true;
            case APPROVE,
                    WITHDRAW_REVIEW,
                    AUTO_MERGE,
                    DISABLE_AUTO_MERGE,
                    UPDATE_BRANCH,
                    CHANGE_BASE,
                    CHECK_OUT,
                    DELETE_BRANCH,
                    REVERT,
                    MARK_READY,
                    CONVERT_TO_DRAFT,
                    REOPEN,
                    ASSIGN,
                    UNASSIGN,
                    REASSIGN,
                    REQUEST_REVIEWS,
                    RENAME,
                    RELABEL,
                    EDIT_BODY,
                    EDIT_COMMENT,
                    COMMENT,
                    HIDE_COMMENT,
                    UNHIDE_COMMENT,
                    DELETE_COMMENT,
                    RELATE,
                    PIN,
                    UNPIN,
                    LOCK,
                    UNLOCK,
                    SUBSCRIBE,
                    UNSUBSCRIBE,
                    REACT,
                    COPILOT_REVIEW,
                    APPROVE_RUNS,
                    RERUN_CHECK,
                    LINK_BRANCH,
                    SWITCH_BRANCH -> false;
        };
    }

    private void updatePull(UnaryOperator<PullScreen> change) {
        OpenRepo open = state.open();
        setOpen(open.withWork(open.work().withPull(open.work().pull().map(change))));
    }

    /** An answer for the open pull request. When it is the last one awaited, the screen is up to date as of now. */
    private void updatePullPart(int number, UnaryOperator<PullScreen> change) {
        updatePullNumbered(number, pull -> {
            PullScreen next = change.apply(pull);
            return pull.busy() && !next.busy() ? next.withUpdatedAt(now()) : next;
        });
    }

    /**
     * Whether A withdrew an approval, which asks for the user's review again, rather than a change request. The reviews
     * shown are still those read before it; when they cannot tell, GitHub's answer is taken as an approval's.
     */
    private boolean approvalWithdrawn(int number) {
        Optional<String> login = state.picker().login();
        return state.open()
                .work()
                .pull()
                .filter(pull -> pull.number() == number)
                .flatMap(PullScreen::detail)
                .filter(detail -> login.isPresent())
                .flatMap(detail -> PullPlan.decision(detail, login.get()))
                .map("APPROVED"::equals)
                .orElse(true);
    }

    private void updatePullNumbered(int number, UnaryOperator<PullScreen> change) {
        if (state.open().work().pull().filter(pull -> pull.number() == number).isPresent()) {
            updatePull(change);
        }
    }

    /** A popup opens over the pull request or issue, never under the help, where ? could not close the help. */
    private boolean popupAllowed() {
        return detailOpen() && !state.helpVisible();
    }

    private boolean detailOpen() {
        return state.detailOpen();
    }

    private boolean issueOpen() {
        return state.issueOpen();
    }

    /** a, m, x, i, u and the editors' Enter propose on whichever is open: the pull request or the issue. */
    private Effect proposeDetail(PullOperation operation) {
        return issueOpen() ? proposeIssue(operation) : proposePull(operation);
    }

    // Issue screen

    private Effect openTransfer() {
        OpenRepo open = state.open();
        IssueScreen issue = open.work().issue().orElseThrow();
        if (detailBusy(open)
                || IssuePlan.refusal(
                                issue.head(),
                                PullOperation.TRANSFER,
                                state.picker().login())
                        .isPresent()) {
            return proposeIssue(PullOperation.TRANSFER);
        }
        long id = nextId();
        setPopup(PullPopup.Transfer.loading(id));
        return new Effect.LoadTransferTargets(id, open.repo(), issue.number());
    }

    public void onTransferTargets(long id, List<IssueClient.TransferTarget> targets, Optional<String> failure) {
        if (state.detailPopup().orElse(null) instanceof PullPopup.Transfer transfer
                && transfer.requestId() == id
                && transfer.targets().isEmpty()) {
            setPopup(transfer.loaded(targets, failure));
        }
    }

    private Effect transferCommand(PullPopup.Transfer picker, Command command) {
        int page = Math.max(1, AppView.readerRows(height) - 2);
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> setPopup(picker.moved(-1));
            case MOVE_DOWN -> setPopup(picker.moved(1));
            case PAGE_UP -> setPopup(picker.moved(-page));
            case PAGE_DOWN -> setPopup(picker.moved(page));
            case HOME -> setPopup(picker.moved(-FAR));
            case END -> setPopup(picker.moved(FAR));
            case BACKSPACE ->
                picker.filter().isEmpty() ? Effect.NONE : setPopup(picker.withFilter(erasedFrom(picker.filter())));
            case CLOSE_OVERLAY ->
                picker.filter().isEmpty() ? setPopup(Optional.empty()) : setPopup(picker.withFilter(""));
            case OPEN -> picker.change().isPresent() ? proposeIssue(PullOperation.TRANSFER) : Effect.NONE;
            default -> Effect.NONE;
        };
    }

    /** The key b on an issue: a branch linked to it, once GitHub said where it can go. */
    private Effect openLinkBranch() {
        return openEditor(item -> {
            long id = nextId();
            OpenRepo open = state.open();
            int number = open.work().issue().orElseThrow().number();
            setReader(Optional.empty());
            setPopup(PullPopup.LinkBranch.loading(id, number, item.title()));
            return new Effect.LoadBranchSource(id, open.repo(), number);
        });
    }

    public void onBranchSource(long requestId, BranchSource source) {
        updateLinkBranch(requestId, branch -> branch.withSource(source));
    }

    public void onBranchSourceFailure(long requestId, String message) {
        updateLinkBranch(requestId, branch -> branch.withFailure(message));
    }

    private void updateLinkBranch(long requestId, UnaryOperator<PullPopup.LinkBranch> change) {
        if (state.issueOpen()
                && state.open().work().issue().flatMap(IssueScreen::popup).orElse(null)
                        instanceof PullPopup.LinkBranch branch
                && branch.requestId() == requestId) {
            updateIssue(issue -> issue.withPopup(Optional.of(change.apply(branch))));
        }
    }

    private Effect linkBranchCommand(PullPopup.LinkBranch branch, Command command) {
        PullPopup.Title name = branch.name();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case FOLD -> setPopup(branch.withName(name.left()));
            case UNFOLD -> setPopup(branch.withName(name.right()));
            case HOME -> setPopup(branch.withName(name.home()));
            case END -> setPopup(branch.withName(name.end()));
            case BACKSPACE -> setPopup(branch.withName(name.backspace()));
            case DELETE -> setPopup(branch.withName(name.delete()));
            case CLOSE_OVERLAY -> setPopup(Optional.empty());
            case NEXT_TAB -> {
                if (branch.source().isEmpty()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                String defaultBranch = branch.source().get().defaultBranch();
                setPopup(branch.withPicking(Optional.of(
                        PullPopup.Base.loading(id, branch.startsFrom().orElse(defaultBranch), defaultBranch))));
                yield new Effect.LoadGitHubBranches(id, branch.source().get().repo(), defaultBranch);
            }
            // The popup itself says what is missing
            case OPEN, SAVE -> branch.change().isPresent() ? proposeIssue(PullOperation.LINK_BRANCH) : Effect.NONE;
            default -> Effect.NONE;
        };
    }

    /** The branches to start from: Enter takes the one under the cursor, Esc goes back to the name. */
    private Effect branchBaseCommand(PullPopup.LinkBranch branch, PullPopup.Base base, Command command) {
        int page = Math.max(1, AppView.readerRows(height) - 2);
        Function<PullPopup.Base, Effect> show = next -> setPopup(branch.withPicking(Optional.of(next)));
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> show.apply(base.moved(-1));
            case MOVE_DOWN -> show.apply(base.moved(1));
            case PAGE_UP -> show.apply(base.moved(-page));
            case PAGE_DOWN -> show.apply(base.moved(page));
            case HOME -> show.apply(base.moved(-FAR));
            case END -> show.apply(base.moved(FAR));
            case BACKSPACE ->
                base.filter().isEmpty() ? Effect.NONE : show.apply(base.withFilter(erasedFrom(base.filter())));
            case CLOSE_OVERLAY ->
                base.filter().isEmpty()
                        ? setPopup(branch.withPicking(Optional.empty()))
                        : show.apply(base.withFilter(""));
            case OPEN ->
                base.chosen().map(name -> setPopup(branch.startingFrom(name))).orElse(Effect.NONE);
            default -> Effect.NONE;
        };
    }

    /**
     * Enter on a linked branch: proposes switching the clone to it, or says why the clone cannot. Without a clone, or for
     * a fork this clone does not know, its repository opens on that branch, and Esc comes back to the issue.
     */
    private Effect openLinkedBranch(LinkedBranch branch) {
        OpenRepo open = state.open();
        boolean here = open.path().isPresent()
                && (branch.repo().equals(open.repo())
                        || RepoPlan.branchRemote(open, branch.repo()).isPresent());
        if (here) {
            Optional<String> refusal = RepoPlan.switchRefusal(open, branch.repo());
            if (refusal.isEmpty()) {
                return proposeIssue(PullOperation.SWITCH_BRANCH);
            }
            updateIssue(issue -> issue.withPopup(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get()))));
            return Effect.NONE;
        }
        if (changeRunsInOpenRepo()) {
            updateIssue(issue -> issue.withPopup(Optional.empty()).withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        setReader(Optional.empty());
        updateIssue(issue -> issue.withPopup(Optional.empty()).withNote(Optional.empty()));
        OpenRepo left = state.open();
        setOpen(OpenRepo.of(branch.repo(), localClone(branch.repo()), cloneRoot)
                .withWork(RepoWork.initial()
                        .returningTo(left)
                        .withRemote(RemoteFiles.reading(nextId(), Optional.of(branch.name())))));
        return reloadRepo();
    }

    /** Enter on an issue in the list: opens it and asks GitHub for it and its comments. Nothing changes on GitHub. */
    private Effect openIssue() {
        OpenRepo open = state.open();
        Optional<WorkItem> selected = open.work().issues().selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        setOpen(open.withWork(open.work()
                .withIssue(Optional.of(IssueScreen.opening(selected.get().number(), false)))));
        // A fresh id per opening: a slow read from an earlier opening of the same issue must not fill this one
        return loadIssue(IssueScreen.Part.all());
    }

    /** Reads only the given parts of the open issue: the rest stays on screen as it is. */
    private Effect loadIssue(Set<IssueScreen.Part> parts) {
        return issueOpen() ? loadIssue(parts, nextId()) : Effect.NONE;
    }

    private Effect loadIssue(Set<IssueScreen.Part> asked, long id) {
        Set<IssueScreen.Part> parts = withEvents(asked, IssueScreen.Part.HEAD, IssueScreen.Part.EVENTS);
        updateIssue(issue -> issue.requesting(parts, id));
        IssueScreen issue = state.open().work().issue().orElseThrow();
        if (parts.contains(IssueScreen.Part.HEAD)) {
            headReads.put(
                    id,
                    new HeadRead(
                            state.open().repo(),
                            issue.head().map(head -> new HeadRead.Shown(head.state(), head.assignees(), List.of()))));
        }
        return new Effect.LoadIssue(id, state.open().repo(), issue.number(), parts);
    }

    /** Waits for Enter. A change GitHub would refuse is refused here, with the reason. */
    private Effect proposeIssue(PullOperation operation) {
        OpenRepo open = state.open();
        if (detailBusy(open)) {
            updateIssue(issue -> issue.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        IssueScreen issue = open.work().issue().orElseThrow();
        Optional<String> refusal =
                IssuePlan.refusal(issue.head(), operation, state.picker().login());
        boolean edit = operation.edit();
        updateIssue(current -> {
            IssueScreen kept = edit ? current : current.withPopup(Optional.empty());
            return refusal.isPresent()
                    ? kept.withProposed(Optional.empty()).withNote(Optional.of(Note.refused(refusal.get())))
                    : kept.withProposed(Optional.of(operation)).withNote(Optional.empty());
        });
        return Effect.NONE;
    }

    /** Enter confirms a proposal on the issue, checked again first; without one, it reads the row in full. */
    private Effect confirmIssue() {
        IssueScreen issue = state.open().work().issue().orElseThrow();
        if (issue.proposed().isEmpty()) {
            return readRow(issue);
        }
        PullOperation operation = issue.proposed().get();
        Optional<String> refusal =
                IssuePlan.refusal(issue.head(), operation, state.picker().login());
        Optional<PullChange> change = issue.change();
        boolean edit = operation.edit();
        if (refusal.isEmpty() && edit && change.isEmpty()) {
            refusal = Optional.of("Nothing to change");
        }
        if (refusal.isPresent()) {
            String reason = refusal.get();
            updateIssue(current -> current.withProposed(Optional.empty())
                    .withPopup(Optional.empty())
                    .withNote(Optional.of(Note.refused(reason))));
            return Effect.NONE;
        }
        long id = nextId();
        OpenRepo open = state.open();
        setOpen(open.withAction(id));
        updateIssue(current -> current.withProposed(Optional.empty())
                .withPopup(keptWhileRunning(current, operation))
                .withRunning(Optional.of(operation))
                .withNote(Optional.empty()));
        if (operation == PullOperation.LINK_BRANCH) {
            PullChange.LinkBranch branch = (PullChange.LinkBranch) change.orElseThrow();
            Optional<String> stays = RepoPlan.switchRefusal(open, branch.target());
            return new Effect.LinkBranch(
                    id,
                    issue.number(),
                    branch,
                    stays.isPresent() ? Optional.empty() : open.path(),
                    RepoPlan.branchRemote(open, branch.target()),
                    stays);
        }
        if (operation == PullOperation.SWITCH_BRANCH) {
            LinkedBranch branch = ((PullChange.SwitchBranch) change.orElseThrow()).branch();
            Optional<String> stays = RepoPlan.switchRefusal(open, branch.repo());
            if (stays.isPresent()) {
                setOpen(open);
                updateIssue(current -> current.withProposed(Optional.empty())
                        .withPopup(Optional.empty())
                        .withNote(Optional.of(Note.refused(stays.get()))));
                return Effect.NONE;
            }
            String remote = RepoPlan.branchRemote(open, branch.repo()).orElseThrow();
            return new Effect.SwitchBranch(
                    id,
                    open.path().orElseThrow(),
                    new PullCheckout(issue.number(), remote, Optional.of(branch.name())));
        }
        return new Effect.RunIssue(id, operation, open.repo(), issue.number(), edit ? change : Optional.empty());
    }

    public Effect onIssueHead(long requestId, Issue head) {
        Optional<HeadRead> read = Optional.ofNullable(headReads.remove(requestId));
        updateIssuePart(head.number(), issue -> issue.withHead(requestId, head));
        read.filter(asked -> !replaced(state.open().work().issue().flatMap(IssueScreen::head), head, Issue::number))
                .ifPresent(asked -> followOnDashboard(
                        asked,
                        shownItem(asked.repo(), head),
                        head.state(),
                        List.of(),
                        item -> item.withShown(head.title(), item.draft(), head.labels(), head.labelColors())
                                .withAssignees(head.assignees())));
        return askMentions();
    }

    public void onIssueEvents(long requestId, int number, List<TimelineEvent> events) {
        updateIssuePart(number, issue -> issue.withEvents(requestId, events));
    }

    public Effect onIssueComments(long requestId, int number, List<Comment> comments) {
        updateIssuePart(number, issue ->
                (IssueScreen) onSameComment(requestId, issue, issue.withComments(requestId, comments)));
        return askMentions();
    }

    private Effect postedCommentRead(Effect read) {
        if (read instanceof Effect.LoadPull load) {
            postedCommentRead = load.requestId();
        } else if (read instanceof Effect.LoadIssue load) {
            postedCommentRead = load.requestId();
        }
        return read;
    }

    public void onIssueLinked(long requestId, int number, List<Linked> linked) {
        onIssueLinked(requestId, number, linked, List.of());
    }

    public void onIssueLinked(long requestId, int number, List<Linked> linked, List<LinkedBranch> branches) {
        updateIssuePart(number, issue -> issue.withLinked(requestId, linked, branches));
        fillLinks();
    }

    public Effect onIssueFailure(long requestId, int number, IssueScreen.Part part, String message) {
        if (part == IssueScreen.Part.HEAD) {
            headReads.remove(requestId);
        }
        updateIssuePart(number, issue -> issue.withFailure(requestId, part, message));
        fillLinks();
        return askMentions();
    }

    /**
     * Shows the outcome of a change on the issue, then reads again what it changed: the issue after an assignment, and
     * the issue and the lists after a rename or a label change, since the lists show titles and labels too.
     */
    public Effect onIssueActionDone(PullActionResult result) {
        if (!isCurrentAction(result.requestId())) {
            return Effect.NONE;
        }
        countAuthorsAgain();
        boolean duplicated = state.open()
                                .work()
                                .issue()
                                .filter(issue -> issue.number() == result.number())
                                .flatMap(IssueScreen::change)
                                .orElse(null)
                        instanceof PullChange.Relate relate
                && relate.add()
                && relate.other().relation() == Linked.Relation.DUPLICATE_OF;
        updateIssueNumbered(result.number(), issue -> (IssueScreen) commented(
                issue.withRunning(Optional.empty()).withNote(Optional.of(new Note(result.ok(), result.message()))),
                result));
        if (result.ok()) {
            RepoRef repo = state.open().repo();
            showAssignment(
                    item -> item.number() == result.number() && item.repo().equals(repo), result.operation());
            // A duplicate is closed as one
            PullOperation done = duplicated ? PullOperation.CLOSE : result.operation();
            if (done == PullOperation.TRANSFER) {
                RepoWork work = state.open().work();
                setOpen(state.open()
                        .withWork(work.withPanes(
                                work.pulls(),
                                work.issues().filtered(item -> item.number() != result.number(), now()))));
                setDashboard(changedOnDashboard(state.dashboard(), repo, result.number(), done));
                state = state.withSearch(state.search()
                        .without(item ->
                                item.number() == result.number() && item.repo().equals(repo)));
                Effect back = closeDetail();
                showNote(new Note(true, result.message()));
                return state.open() != null && state.open().repo().equals(repo)
                        ? Effect.all(back, loadIssueList())
                        : back;
            }
            if (leavesTheLists(done)) {
                shutInLists(result.number(), done);
            }
            setDashboard(changedOnDashboard(state.dashboard(), repo, result.number(), done));
        }
        // Read again even when refused: the branch may exist all the same, or the clone be on it
        if (result.operation() == PullOperation.LINK_BRANCH) {
            Effect read = loadIssue(EnumSet.of(IssueScreen.Part.LINKED, IssueScreen.Part.EVENTS));
            return state.open().path().isPresent() ? Effect.all(read, reloadClone()) : read;
        }
        if (result.operation() == PullOperation.SWITCH_BRANCH) {
            return reloadClone();
        }
        if (result.ok() && result.operation() == PullOperation.COMMENT) {
            return postedCommentRead(loadIssue(EnumSet.of(IssueScreen.Part.COMMENTS)));
        }
        if (result.ok() && (result.operation().moderates() || result.operation() == PullOperation.EDIT_COMMENT)) {
            return loadIssue(EnumSet.of(IssueScreen.Part.COMMENTS));
        }
        if (result.ok() && result.operation() == PullOperation.REACT) {
            return loadIssue(EnumSet.of(IssueScreen.Part.HEAD, IssueScreen.Part.COMMENTS));
        }
        // The lists do not show whether a conversation is locked or subscribed to: only the head is read again
        if (result.operation().locks() || result.operation().subscribes()) {
            return loadIssue(EnumSet.of(IssueScreen.Part.HEAD));
        }
        if (result.operation() == PullOperation.RELATE) {
            updateIssueNumbered(
                    result.number(),
                    issue -> issue.popup()
                            .filter(PullPopup.Relations.class::isInstance)
                            .map(relations -> issue.withPopup(
                                    Optional.of(((PullPopup.Relations) relations).withChange(Optional.empty()))))
                            .orElse(issue));
            // The other issue's place in the lists changed too: its parent, its sub-issue count or its blockers. A
            // duplicate closes the issue, so its state is read again.
            EnumSet<IssueScreen.Part> parts = duplicated
                    ? EnumSet.of(IssueScreen.Part.HEAD, IssueScreen.Part.LINKED)
                    : EnumSet.of(IssueScreen.Part.LINKED);
            return result.ok() ? new Effect.Batch(List.of(loadIssue(parts), loadIssueList())) : Effect.NONE;
        }
        if (result.ok() && !isAssignment(result.operation())) {
            return new Effect.Batch(List.of(loadIssue(EnumSet.of(IssueScreen.Part.HEAD)), loadIssueList()));
        }
        return loadIssue(EnumSet.of(IssueScreen.Part.HEAD));
    }

    private void updateIssue(UnaryOperator<IssueScreen> change) {
        OpenRepo open = state.open();
        setOpen(open.withWork(open.work().withIssue(open.work().issue().map(change))));
    }

    /** An answer for the open issue. When it is the last one awaited, the screen is up to date as of now. */
    private void updateIssuePart(int number, UnaryOperator<IssueScreen> change) {
        updateIssueNumbered(number, issue -> {
            IssueScreen next = change.apply(issue);
            return issue.busy() && !next.busy() ? next.withUpdatedAt(now()) : next;
        });
    }

    private void updateIssueNumbered(int number, UnaryOperator<IssueScreen> change) {
        if (state.open() != null
                && state.open()
                        .work()
                        .issue()
                        .filter(issue -> issue.number() == number)
                        .isPresent()) {
            updateIssue(change);
        }
    }

    private boolean pullOpen() {
        return state.pullOpen();
    }

    private static boolean isBusy(OpenRepo open) {
        return open.running().isPresent()
                || open.work().detail().flatMap(DetailScreen::running).isPresent();
    }

    /** A change on the open pull request or issue waits for a repository bulk too: the bulk may name the same item. */
    private static boolean detailBusy(OpenRepo open) {
        return isBusy(open)
                || open.work()
                        .discussion()
                        .filter(screen -> screen.edit().running() != 0)
                        .isPresent()
                || open.work().bulk().running().isPresent();
    }

    private boolean isCurrent(long requestId) {
        return state.open() != null && state.open().requestId() == requestId;
    }

    private boolean isCurrentLists(long requestId) {
        return state.open() != null && state.open().listsId() == requestId;
    }

    private boolean isCurrentAction(long requestId) {
        return state.open() != null && state.open().actionId() == requestId;
    }

    private long nextId() {
        return ++sequence;
    }

    private void setOpen(OpenRepo open) {
        state = state.withOpen(open);
    }

    private void setDashboard(Dashboard dashboard) {
        state = state.withDashboard(dashboard);
    }

    private void setInbox(Inbox inbox) {
        state = state.withInbox(inbox);
    }

    private void setFeed(Feed feed) {
        state = state.withFeed(feed);
    }

    /** A key that edits a text of several lines, or null for another key. Enter starts a new line. */
    static TextEdit edited(TextEdit edit, Command command, int width, int page) {
        return switch (command) {
            case MOVE_UP -> edit.up(width);
            case MOVE_DOWN -> edit.down(width);
            case PAGE_UP -> edit.up(width, page);
            case PAGE_DOWN -> edit.down(width, page);
            case FOLD -> edit.left();
            case UNFOLD -> edit.right();
            case HOME -> edit.home();
            case END -> edit.end();
            case BACKSPACE -> edit.backspace();
            case DELETE -> edit.delete();
            case OPEN -> edit.newline();
            default -> null;
        };
    }

    /** {@code value} with {@code added} at the caret, which goes after it. */
    private String typedInto(String value, String added) {
        caret = caret.typed(value, added);
        return caret.text();
    }

    /** {@code value} without the character before the caret. */
    private String erasedFrom(String value) {
        caret = caret.erased(value);
        return caret.text();
    }

    /** {@code value} with the word at the caret completed, as far as {@code vocabulary} agrees. */
    private String completedIn(String value, List<String> vocabulary) {
        caret = caret.completed(value, vocabulary);
        return caret.text();
    }

    /**
     * The keyboard help takes every key: {@code /} types a keyword that narrows the shortcuts, Enter keeps it, Esc
     * clears it and then closes the popup, and {@code ?} closes it at once.
     */
    private Effect helpCommand(Command command, int pageRows) {
        KeyHelp help = state.help();
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> scrollHelp(-1);
            case MOVE_DOWN -> scrollHelp(1);
            case PAGE_UP -> scrollHelp(-pageRows);
            case PAGE_DOWN -> scrollHelp(pageRows);
            case HOME -> scrollHelp(-FAR);
            case END -> scrollHelp(FAR);
            case TOGGLE_HELP -> {
                state = state.withHelp(KeyHelp.CLOSED);
                yield Effect.NONE;
            }
            case CLOSE_OVERLAY -> closeHelp();
            case START_FILTER -> {
                state = state.withHelp(help.withTyping(true));
                yield Effect.NONE;
            }
            case OPEN -> {
                if (help.typing()) {
                    state = state.withHelp(help.withTyping(false));
                }
                yield Effect.NONE;
            }
            case BACKSPACE -> {
                if (help.typing() && !help.keyword().isEmpty()) {
                    state = state.withHelp(help.withKeyword(erasedFrom(help.keyword())));
                }
                yield Effect.NONE;
            }
            default -> Effect.NONE;
        };
    }

    /** Moves the help's list by {@code delta} rows, stopping at its first and its last row. */
    private Effect scrollHelp(int delta) {
        KeyHelp help = state.help();
        int rows = KeyMap.helpRows(KeyMap.matching(help.keyword()));
        int last = Math.max(0, rows - help.visibleRows(height));
        state = state.withHelp(help.withScroll(Math.min(Math.max(help.scroll() + delta, 0), last)));
        return Effect.NONE;
    }

    /** Esc clears the keyword first; with none set, it closes the help. */
    private Effect closeHelp() {
        KeyHelp help = state.help();
        state = state.withHelp(help.active() ? help.withKeyword("").withTyping(false) : KeyHelp.CLOSED);
        return Effect.NONE;
    }

    private Effect typeHelp(int codePoint) {
        KeyHelp help = state.help();
        if (help.typing()) {
            state = state.withHelp(help.withKeyword(typedInto(help.keyword(), Character.toString(codePoint))));
        }
        return Effect.NONE;
    }

    private Effect backspace() {
        PickerState picker = state.picker();
        if (state.screen() == Screen.PICKER && picker.context().open()) {
            Context context = picker.context();
            if (!context.slug().isEmpty()) {
                String slug = context.slug();
                slug = erasedFrom(slug);
                setPicker(picker.withContext(new Context(true, context.cursor(), slug, "", false)));
            }
        } else if (state.screen() == Screen.PICKER) {
            // The picker keeps its own filter: an empty one has nothing to erase
            if (picker.filtering() && !picker.filter().isEmpty()) {
                String filter = picker.filter();
                setPicker(picker.withFilter(erasedFrom(filter), true, 0));
            }
        } else if (filtering()) {
            focusedFilter().filter(filter -> !filter.keyword().isEmpty()).ifPresent(filter -> {
                String keyword = filter.keyword();
                keyword = erasedFrom(keyword);
                setFocusedFilter(filter.withKeyword(keyword, true));
            });
        }
        return Effect.NONE;
    }

    /** Esc closes the first thing open: help, a proposal, the scope dialog, the filter. A repository then goes home. */
    private Effect closeOverlay() {
        if (state.helpVisible()) {
            return closeHelp();
        }
        if (state.screen() == Screen.DASHBOARD && state.dashboard().bulk().escapable()) {
            setDashboard(state.dashboard().withBulk(state.dashboard().bulk().escaped()));
            return Effect.NONE;
        }
        if (state.screen() == Screen.REPOSITORY
                && state.open().work().onItemList()
                && !state.open().work().detailOpen()
                && state.open().work().bulk().holdsEscape()) {
            OpenRepo open = state.open();
            RepoWork work = open.work();
            setOpen(open.withWork(work.withBulk(work.bulk().escaped())));
            return Effect.NONE;
        }
        if (state.screen() == Screen.REPOSITORY && state.open().work().detailOpen()) {
            return closeDetail();
        }
        if (state.screen() == Screen.REPOSITORY && state.open().proposed().isPresent()) {
            setOpen(state.open().withProposed(Optional.empty()));
            return Effect.NONE;
        }
        // The filter of the focused list goes before the screen does, as the picker's filter does below
        Optional<ListFilter> filter = focusedFilter().filter(ListFilter::active);
        if (filter.isPresent()) {
            setFocusedFilter(filter.get().withKeyword("", false));
            return Effect.NONE;
        }
        // The chosen workflow goes next, as a filter does
        if (onActions() && state.open().work().actions().workflow().isPresent()) {
            return narrowRuns(Optional.empty());
        }
        Optional<Effect> everyCategory = discussions.leaveCategory();
        if (everyCategory.isPresent()) {
            return everyCategory.get();
        }
        PickerState picker = state.picker();
        if (picker.context().open()) {
            Context context = picker.context();
            if (context.confirmEverything()) {
                setPicker(picker.withContext(new Context(true, context.cursor(), "", "", false)));
            } else if (!context.slug().isEmpty() || !context.error().isEmpty()) {
                setPicker(picker.withContext(new Context(true, context.cursor(), "", "", false)));
            } else {
                setPicker(picker.withContext(Context.closed()));
            }
            return Effect.NONE;
        }
        // Only on the list itself: a repository opened from a filtered list goes back to it as it was
        if (state.screen() == Screen.PICKER
                && (picker.filtering() || !picker.filter().isEmpty())) {
            setPicker(picker.withFilter("", false, 0));
            return Effect.NONE;
        }
        if (state.screen() == Screen.REPOSITORY
                && state.open().work().returnRepo().isPresent()) {
            setOpen(state.open().work().returnRepo().get());
            return reloadRepo();
        }
        if (profiles.returnsFrom(state.screen())) {
            return backToProfile();
        }
        if (state.screen() == Screen.REPOSITORY) {
            state = new AppState(
                    state.home(),
                    state.home(),
                    state.open(),
                    picker,
                    state.dashboard(),
                    state.inbox(),
                    state.feed(),
                    state.search(),
                    KeyHelp.CLOSED);
            // Started on a repository, the dashboard has not searched yet
            if (state.screen() == Screen.DASHBOARD && !state.dashboard().loaded()) {
                return loadDashboard(false);
            }
        }
        return Effect.NONE;
    }

    // Inbox

    /**
     * Every key on the inbox. While a change waits for Enter, only Enter, Esc, the help and q act, so nothing changes
     * what the confirmation names.
     */
    private Effect inboxCommand(Command command, int pageRows) {
        Inbox inbox = state.inbox();
        if (inbox.triage().proposed().isPresent()) {
            return switch (command) {
                case QUIT -> Effect.QUIT;
                case OPEN -> confirmInbox();
                case CLOSE_OVERLAY -> {
                    setInbox(inbox.withTriage(inbox.triage().escaped()));
                    yield Effect.NONE;
                }
                case TOGGLE_HELP -> {
                    state = state.withHelp(KeyHelp.opened());
                    yield Effect.NONE;
                }
                default -> Effect.NONE;
            };
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            // R replies on a pull request; here, as elsewhere, it refreshes
            case REFRESH, REPLY -> refresh();
            case SHOW_DASHBOARD -> showDashboard();
            case FORKS -> showFeed();
            case SHOW_PICKER -> showPicker();
            case NEXT_TAB -> cycleTab(true);
            case PREVIOUS_TAB -> cycleTab(false);
            case TOGGLE_HELP -> {
                state = state.withHelp(KeyHelp.opened());
                yield Effect.NONE;
            }
            case CLOSE_OVERLAY -> closeInboxOverlay();
            case MOVE_UP -> move(-1);
            case MOVE_DOWN -> move(1);
            case PAGE_UP -> move(-pageRows);
            case PAGE_DOWN -> move(pageRows);
            case HOME -> move(-FAR);
            case END -> move(FAR);
            case COPILOT -> openSelectedRepository(inbox.selected().map(Notification::repo));
            case OPEN -> open();
            case OPEN_BROWSER -> openInBrowser();
            case MARK -> {
                inbox.selected()
                        .ifPresent(thread ->
                                setInbox(inbox.withTriage(inbox.triage().toggled(thread))));
                yield Effect.NONE;
            }
            case MARK_ALL -> {
                List<Notification> shown = inbox.rows();
                if (!shown.isEmpty()) {
                    setInbox(inbox.withTriage(inbox.triage().toggledAll(shown)));
                }
                yield Effect.NONE;
            }
            // GitHub's own inbox keys: I marks read, E marks done, M unsubscribes; x closes as it does elsewhere
            case ASSIGN, ASSIGNEES -> proposeInbox(InboxOperation.READ);
            case EDIT_TITLE, CLOSE -> proposeInbox(InboxOperation.DONE);
            case MERGE -> proposeInbox(InboxOperation.UNSUBSCRIBE);
            case CHANGE_SCOPE -> {
                if (inbox.triage().running().isPresent()) {
                    yield refuseInbox(WAIT);
                }
                setInbox(inbox.toggledUnreadOnly());
                yield loadInbox();
            }
            case START_FILTER -> startFilter();
            case SORT -> sort();
            case COMPLETE -> complete();
            case BACKSPACE -> backspace();
            default -> Effect.NONE;
        };
    }

    /** Esc on the inbox: the marks and the note go first, as on the dashboard, then the filter. */
    private Effect closeInboxOverlay() {
        Inbox inbox = state.inbox();
        if (inbox.triage().escapable()) {
            setInbox(inbox.withTriage(inbox.triage().escaped()));
            return Effect.NONE;
        }
        if (inbox.filter().active()) {
            setInbox(inbox.withFilter(inbox.filter().withKeyword("", false)));
        }
        return Effect.NONE;
    }

    /** The key N: the inbox becomes the home, and it is read the first time it is shown. */
    private Effect showInbox() {
        if (state.screen() == Screen.PICKER && state.picker().context().open()) {
            return Effect.NONE;
        }
        state = new AppState(
                Screen.INBOX,
                Screen.INBOX,
                state.open(),
                state.picker(),
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                state.help());
        return state.inbox().asked() ? Effect.NONE : loadInbox();
    }

    /** Reads the inbox. The threads already on screen stay until GitHub's answer replaces them. */
    private Effect loadInbox() {
        long id = nextId();
        setInbox(state.inbox().requesting(id));
        return new Effect.LoadInbox(id, state.inbox().unreadOnly());
    }

    /**
     * Enter on the inbox: confirms the change proposed, or opens the pull request or the issue under the cursor on its
     * screen, or a release on its repository's releases tab. Any other thread opens with o only. Opening changes nothing
     * on GitHub: the thread stays unread.
     */
    private Effect openFromInbox() {
        Inbox inbox = state.inbox();
        if (inbox.triage().proposed().isPresent()) {
            return confirmInbox();
        }
        Optional<Notification> selected = inbox.selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        Notification thread = selected.get();
        if (!thread.openable()) {
            return Effect.NONE;
        }
        if (changeRunsInOpenRepo()) {
            return refuseInbox(WAIT);
        }
        if (thread.subject() == Notification.Subject.DISCUSSION)
            return fromHome(thread.repo(), 0, Optional.of(thread.title()), Screen.INBOX);
        if (thread.subject() == Notification.Subject.RELEASE) {
            return openRelease(thread.repo(), thread.release().getAsLong(), Screen.INBOX);
        }
        if (thread.subject() == Notification.Subject.ALERT) {
            return openAlertThread(thread.repo(), thread.alert().orElseThrow());
        }
        return openDetail(
                thread.repo(),
                thread.number().getAsInt(),
                thread.subject() == Notification.Subject.PULL_REQUEST,
                Screen.INBOX);
    }

    /**
     * Opens {@code repo} with the inbox as its home and its security popup on the kind a notification is about. Once
     * the list is read, {@link SecurityModel#onSecurityAlerts} opens the alert it names; without one, a note says the
     * list shows them all. Esc closes the page, then the popup, then goes back to the inbox. Nothing changes on GitHub.
     */
    private Effect openAlertThread(RepoRef repo, Notification.AlertLink link) {
        PickerState picker = state.picker();
        OpenRepo open = OpenRepo.of(repo, localClone(repo), cloneRoot);
        state = new AppState(
                Screen.REPOSITORY,
                Screen.INBOX,
                open,
                picker,
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        Effect repository = reloadRepo();
        return new Effect.Batch(List.of(repository, security.openThread(repo, link)));
    }

    /**
     * Opens the releases tab of {@code repo}, with the inbox or the feed as its home, and reads its releases. Once they are listed,
     * {@link #onReleases} puts the cursor on the release {@code id} names and opens it over the tab: Esc closes it onto
     * the tab, and Esc again goes back there. Its repository replaces the open one.
     */
    private Effect openRelease(RepoRef repo, long id, Screen from) {
        RepoWork work = RepoWork.initial().withSection(Section.RELEASES);
        work = work.withReleases(work.releases().targeting(OptionalLong.of(id)));
        PickerState picker = state.picker();
        OpenRepo open = OpenRepo.of(repo, localClone(repo), cloneRoot).withWork(work);
        state = new AppState(
                Screen.REPOSITORY,
                from,
                open,
                picker,
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        Effect repository = reloadRepo();
        return new Effect.Batch(List.of(repository, loadReleases()));
    }

    /**
     * Proposes a change on the marked threads, or on the one under the cursor. Marking read leaves out the threads
     * already read; with none left, the key is refused.
     */
    private Effect proposeInbox(InboxOperation operation) {
        Inbox inbox = state.inbox();
        if (inbox.triage().running().isPresent()) {
            return refuseInbox(WAIT);
        }
        List<Notification> targets = inbox.targets();
        if (operation == InboxOperation.READ) {
            targets = targets.stream().filter(Notification::unread).toList();
            if (targets.isEmpty() && !inbox.targets().isEmpty()) {
                setInbox(inbox.withTriage(
                        inbox.triage().withNote(Optional.of(Note.info("Already read: nothing to mark")))));
                return Effect.NONE;
            }
        }
        if (targets.isEmpty()) {
            return Effect.NONE;
        }
        stopTyping();
        setInbox(state.inbox().withTriage(state.inbox().triage().proposing(operation, targets)));
        return Effect.NONE;
    }

    private Effect refuseInbox(String reason) {
        Inbox inbox = state.inbox();
        setInbox(inbox.withTriage(inbox.triage().withNote(Optional.of(Note.refused(reason)))));
        return Effect.NONE;
    }

    /** Enter on a proposed change: the only way a change on the inbox starts. */
    private Effect confirmInbox() {
        Inbox inbox = state.inbox();
        Inbox.Triage.Proposal proposal = inbox.triage().proposed().orElseThrow();
        long id = nextId();
        setInbox(inbox.withTriage(inbox.triage().started(id, proposal)));
        return new Effect.RunInbox(id, proposal.operation(), proposal.threads());
    }

    public void onInbox(long requestId, List<Notification> threads) {
        if (requestId == state.inbox().requestId()) {
            setInbox(state.inbox().withThreads(threads, now()));
        }
    }

    public void onInboxFailure(long requestId, String message) {
        if (requestId == state.inbox().requestId()) {
            setInbox(state.inbox().withFailure(message, now()));
        }
    }

    public void onInboxSignIn(long requestId) {
        if (requestId == state.inbox().requestId()) {
            setInbox(state.inbox().needingSignIn(now()));
        }
    }

    /**
     * A change on the inbox has run: it is matched by its id, so it applies even after the user left the inbox. A read
     * or a done that changed something reads the inbox again, so the page fills up with the threads after it.
     */
    public Effect onInboxDone(InboxResult result) {
        Inbox inbox = state.inbox();
        boolean current = inbox.triage()
                .running()
                .filter(running -> running.requestId() == result.requestId())
                .isPresent();
        if (!current) {
            return Effect.NONE;
        }
        setInbox(inbox.applied(result, new Note(result.allOk(), result.summary())));
        boolean listed = result.operation() != InboxOperation.UNSUBSCRIBE;
        return listed && result.anySucceeded() ? loadInbox() : Effect.NONE;
    }

    private Effect showSearch() {
        if (state.screen() == Screen.PICKER && state.picker().context().open()) return Effect.NONE;
        state = new AppState(
                Screen.SEARCH,
                Screen.SEARCH,
                state.open(),
                state.picker(),
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                state.help());
        return Effect.NONE;
    }

    /** The keys that mark results and change them, as on the dashboard. Empty for a key of the search itself. */
    private Optional<Effect> searchBulkCommand(Command command) {
        if (!onHomeItemList() || state.search().draft().typing()) {
            return Optional.empty();
        }
        Dashboard.Bulk bulk = state.search().bulk();
        boolean proposed = bulk.proposed().isPresent();
        return switch (command) {
            case MARK -> Optional.of(toggleMark());
            case MARK_ALL ->
                Optional.of(
                        state.search().rows().isEmpty()
                                ? Effect.NONE
                                : setListBulk(bulk.toggledAll(state.search().rows())));
            case APPROVE -> Optional.of(proposeBulk(PullOperation.APPROVE));
            case MERGE -> Optional.of(proposeBulk(PullOperation.MERGE));
            case WITHDRAW_REVIEW -> Optional.of(proposeWithdrawReview());
            case CLOSE -> Optional.of(switchCloseReason() ? Effect.NONE : proposeClose());
            case ASSIGN -> Optional.of(proposeAssignment(PullOperation.ASSIGN));
            case UPDATE, UPDATE_DEFAULT -> Optional.of(proposeAssignment(PullOperation.UNASSIGN));
            case DRAFT, TAGS -> Optional.of(proposeListDraft());
            case EDIT_LABELS, HISTORY -> Optional.of(openBulkLabels(Picking.LABELS));
            case ASSIGNEES -> Optional.of(openBulkLabels(Picking.ASSIGNEES));
            case OPEN -> proposed ? Optional.of(confirmBulk()) : Optional.empty();
            // Under the confirmation, no key opens or types something else
            case START_FILTER, CHANGE_SCOPE, COPILOT -> proposed ? Optional.of(Effect.NONE) : Optional.empty();
            case CLOSE_OVERLAY ->
                state.searchHoldsEscape() ? Optional.of(setListBulk(bulk.escaped())) : Optional.empty();
            default -> Optional.empty();
        };
    }

    private Effect searchCommand(Command command, int pageRows) {
        Optional<Effect> bulk = searchBulkCommand(command);
        if (bulk.isPresent()) {
            return bulk.get();
        }
        return switch (command) {
            case COPILOT ->
                openSelectedRepository(
                        state.search().code().shown()
                                ? state.search()
                                        .code()
                                        .selected()
                                        .map(row -> row.file().repo())
                                : state.search().selected().map(WorkItem::repo));
            case OPEN -> state.search().typed().typing() ? submitSearch() : openResult();
            case CHANGE_SCOPE -> {
                CodeSearch code = state.search().code();
                setCode(code.showing(!code.shown()));
                yield Effect.NONE;
            }
            case CLOSE_OVERLAY -> {
                if (state.searchLeaves()) {
                    state = state.withSearch(state.search().withoutEdit());
                    state = state.withScreen(Screen.REPOSITORY, state.home());
                } else if (state.search().edited())
                    state = state.withSearch(state.search().withoutEdit());
                else if (state.search().note().isPresent())
                    state = state.withSearch(state.search().withNote(Optional.empty()));
                else state = state.withSearch(state.search().cleared());
                yield Effect.NONE;
            }
            case FORKS -> showFeed();
            default -> homeListCommand(command, pageRows);
        };
    }

    private void setCode(CodeSearch code) {
        state = state.withSearch(state.search().withCode(code).withNote(Optional.empty()));
    }

    /** The code of {@code repo} on the Search tab, its name typed already; a search of it done before is shown again. */
    private Effect searchCodeOf(RepoRef repo) {
        String scope = "repo:" + repo.fullName();
        CodeSearch code = state.search().code().showing(true);
        boolean searched = List.of(code.query().split("\\s+")).contains(scope);
        setCode(searched ? code : code.cleared().editing(ListFilter.initial().withKeyword(scope + " ", true)));
        state = state.withScreen(Screen.SEARCH, state.home());
        return Effect.NONE;
    }

    private Effect submitCode() {
        CodeSearch code = state.search().code();
        String terms = code.draft().keyword().strip();
        if (terms.isEmpty()) {
            setCode(code.cleared());
            return Effect.NONE;
        }
        long id = nextId();
        setCode(code.searching(terms, id));
        return new Effect.SearchCode(id, terms, 1);
    }

    /**
     * The page after the results, or the first one again: GitHub allows 10 code searches a minute, too few to read
     * every page on screen again.
     */
    private Effect readCode(boolean more) {
        CodeSearch code = state.search().code();
        if (code.query().isEmpty() || code.loading()) {
            return Effect.NONE;
        }
        long id = nextId();
        setCode(code.reading(id, more));
        return new Effect.SearchCode(id, code.query(), more ? code.pages() + 1 : 1);
    }

    public void onCodeSearch(long id, CodeMatches answer) {
        CodeSearch code = state.search().code();
        if (id != 0 && code.requestId() == id) {
            state = state.withSearch(state.search().withCode(code.answered(answer)));
        }
    }

    public void onCodeSearchFailure(long id, String message) {
        CodeSearch code = state.search().code();
        if (id != 0 && code.requestId() == id) {
            state = state.withSearch(state.search().withCode(code.failed(message)));
        }
    }

    /** Shows the file under the cursor at its matching line; Esc comes back to the results. */
    private Effect openMatch() {
        Optional<CodeSearch.Row> selected = state.search().code().selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        CodeMatches.File file = selected.get().file();
        long id = nextId();
        TextLinks.Destination target = new TextLinks.Destination(
                file.repo(), 0, Optional.empty(), Optional.of(file.commit() + "/" + file.path()), Optional.empty(), 0);
        showJump(new CodeJump.Loading(file.url(), id, target, selected.get().hit()));
        return new Effect.ReadFound(id, file.repo(), file.path(), file.commit());
    }

    private Effect openResult() {
        if (state.search().code().shown()) {
            return openMatch();
        }
        Optional<WorkItem> selected = state.search().selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        if (changeRunsInOpenRepo()) {
            showNote(Note.refused(WAIT));
            return Effect.NONE;
        }
        WorkItem item = selected.get();
        return openDetail(item.repo(), item.number(), item.kind() == WorkItem.Kind.PULL_REQUEST, Screen.SEARCH);
    }

    private Effect submitSearch() {
        if (state.search().code().shown()) {
            return submitCode();
        }
        String terms = state.search().draft().keyword().strip();
        if (terms.isEmpty()) {
            state = state.withSearch(state.search().cleared());
            return Effect.NONE;
        }
        long id = nextId();
        state = state.withSearch(state.search().searching(terms, id));
        return new Effect.GlobalQuery(id, terms, 1, 1);
    }

    /** The page after the results, or with {@code more} false every page on screen again: the results stay meanwhile. */
    private Effect readSearch(boolean more) {
        GlobalSearch search = state.search();
        if (search.query().isEmpty()) {
            return Effect.NONE;
        }
        int pages = search.results() instanceof Items.Ready ready ? ready.pages() : 1;
        long id = nextId();
        boolean shown = search.results() instanceof Items.Ready;
        state = state.withSearch(shown ? search.reading(id, more) : search.searching(search.query(), id));
        return more
                ? new Effect.GlobalQuery(id, search.query(), pages + 1, 1)
                : new Effect.GlobalQuery(id, search.query(), 1, pages);
    }

    /** The search results follow a change made here, as the dashboard does: neither is searched again after it. */
    private void showInSearch(UnaryOperator<WorkItem> change) {
        state = state.withSearch(state.search().mapped(change));
    }

    private void showInSearch(Predicate<WorkItem> changed, UnaryOperator<WorkItem> change) {
        showInSearch(item -> changed.test(item) ? change.apply(item) : item);
    }

    private Effect moveSearch(int delta) {
        if (state.search().code().shown()) {
            setCode(state.search().code().moved(delta));
            return delta > 0 && state.search().code().wantsMore() ? readCode(true) : Effect.NONE;
        }
        // What a copy or a change did goes with the next move; what failed stays until Esc
        GlobalSearch moved = state.search().moved(delta);
        GlobalSearch search = moved.withNote(moved.note().filter(note -> !note.ok()));
        state = state.withSearch(search);
        return delta > 0
                        && search.requestId() == 0
                        && search.results() instanceof Items.Ready ready
                        && ready.more()
                        && search.cursor() == search.rows().size() - 1
                ? readSearch(true)
                : Effect.NONE;
    }

    public void onGlobalSearch(long id, Items answer) {
        if (id != 0 && state.search().requestId() == id)
            state = state.withSearch(state.search().answered(answer));
    }

    // Feed

    /** Every key on the feed: it only moves, filters, opens and reads, so any other key does nothing. */
    private Effect feedCommand(Command command, int pageRows) {
        return switch (command) {
            case COPILOT ->
                openSelectedRepository(
                        state.feed().selected().map(group -> group.newest().repo()));
            case CLOSE_OVERLAY -> closeFeedOverlay();
            case CHANGE_SCOPE -> openSources();
            default -> homeListCommand(command, pageRows);
        };
    }

    private Effect homeListCommand(Command command, int pageRows) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case REFRESH, REPLY -> refresh();
            case SHOW_DASHBOARD -> showDashboard();
            case SHOW_INBOX -> showInbox();
            // P pushes on the overview only, and shows the repository list elsewhere
            case SHOW_PICKER, PUSH -> showPicker();
            case NEXT_TAB -> cycleTab(true);
            case PREVIOUS_TAB -> cycleTab(false);
            case TOGGLE_HELP -> {
                state = state.withHelp(KeyHelp.opened());
                yield Effect.NONE;
            }
            case START_FILTER -> startFilter();
            case COMPLETE -> complete();
            case BACKSPACE -> backspace();
            case MOVE_UP -> move(-1);
            case MOVE_DOWN -> move(1);
            case PAGE_UP -> move(-pageRows);
            case PAGE_DOWN -> move(pageRows);
            case HOME -> move(-FAR);
            case END -> move(FAR);
            case OPEN -> open();
            case OPEN_BROWSER -> openInBrowser();
            default -> Effect.NONE;
        };
    }

    /** Esc on the feed: the note goes first, then the filter, which is then saved empty. */
    private Effect closeFeedOverlay() {
        Feed feed = state.feed();
        if (feed.note().isPresent()) {
            setFeed(feed.withNote(Optional.empty()));
        } else if (feed.filter().active()) {
            setFeed(feed.withFilter(feed.filter().withKeyword("", false)));
        } else if (profiles.returnsFrom(Screen.FEED)) {
            return backToProfile();
        } else if (feedOverRepository()) {
            return backFromFeed();
        }
        return Effect.NONE;
    }

    /** The key F on the dashboard and the inbox: the feed becomes the home, and it is read the first time it is shown. */
    private Effect showFeed() {
        if (state.screen() == Screen.PICKER && state.picker().context().open()) {
            return Effect.NONE;
        }
        state = new AppState(
                Screen.FEED,
                Screen.FEED,
                state.open(),
                state.picker(),
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                state.help());
        return state.feed().asked() ? Effect.NONE : loadFeed();
    }

    /**
     * The key A on a repository's overview: its activity on the feed, over the repository, where Esc comes back. The
     * home stays what it was.
     */
    private Effect showActivity() {
        state = new AppState(
                Screen.FEED,
                state.home(),
                state.open(),
                state.picker(),
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        return showSource(new FeedSource.Repository(state.open().repo()));
    }

    /** Whether the feed was opened with A over the open repository: Esc goes back to it then. */
    private boolean feedOverRepository() {
        return state.screen() == Screen.FEED && state.home() != Screen.FEED && state.open() != null;
    }

    private Effect backFromFeed() {
        state = new AppState(
                Screen.REPOSITORY,
                state.home(),
                state.open(),
                state.picker(),
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        return Effect.NONE;
    }

    /**
     * Shows the activity of {@code source} on the feed, read again unless it is already shown. The rows of another
     * source go at once, and a read still on its way for it is dropped.
     */
    private Effect showSource(FeedSource source) {
        Feed feed = state.feed();
        if (feed.source().equals(source) && feed.asked()) {
            return Effect.NONE;
        }
        setFeed(feed.from(source));
        return loadFeed();
    }

    /** {@code c} on the feed: the popup lists the sources, its cursor and mark on the one shown. */
    private Effect openSources() {
        Feed feed = state.feed();
        int shown = Feed.choices(feed.source(), state.picker().organisations()).indexOf(feed.source());
        setFeed(feed.withChooser(Optional.of(Math.max(0, shown))));
        return Effect.NONE;
    }

    /**
     * The source popup takes the keys while it is open: it moves, shows the source under the cursor or closes, nothing
     * else. Enter reads only that source, and reads nothing when it is the one shown.
     */
    private Effect sourceChooserCommand(Command command, int pageRows) {
        Feed feed = state.feed();
        List<FeedSource> sources = Feed.choices(feed.source(), state.picker().organisations());
        int cursor = feed.choosing().orElseThrow();
        int last = sources.size() - 1;
        switch (command) {
            case QUIT -> {
                return Effect.QUIT;
            }
            case MOVE_UP -> setFeed(feed.withChooser(Optional.of(Math.max(cursor - 1, 0))));
            case MOVE_DOWN -> setFeed(feed.withChooser(Optional.of(Math.min(cursor + 1, last))));
            case PAGE_UP -> setFeed(feed.withChooser(Optional.of(Math.max(cursor - pageRows, 0))));
            case PAGE_DOWN -> setFeed(feed.withChooser(Optional.of(Math.min(cursor + pageRows, last))));
            case HOME -> setFeed(feed.withChooser(Optional.of(0)));
            case END -> setFeed(feed.withChooser(Optional.of(last)));
            case CLOSE_OVERLAY -> setFeed(feed.withChooser(Optional.empty()));
            case OPEN -> {
                setFeed(feed.withChooser(Optional.empty()));
                return showSource(sources.get(cursor));
            }
            default -> {}
        }
        return Effect.NONE;
    }

    /** Reads the feed. The events already on screen stay until GitHub's answer replaces them. */
    private Effect loadFeed() {
        long id = nextId();
        setFeed(state.feed().requesting(id));
        return new Effect.LoadFeed(id, state.feed().source());
    }

    /**
     * Enter on the feed: opens what the event is about on its own screen, where Esc leads back to the feed. A deleted
     * branch, and a page gh-luna has no screen for, say so and stay on the feed.
     */
    private Effect openFromFeed() {
        Optional<FeedGroup> selected = state.feed().selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        setFeed(state.feed().withNote(Optional.empty()));
        if (changeRunsInOpenRepo()) {
            return feedNote(Note.refused(WAIT));
        }
        FeedEvent event = selected.get().newest();
        return switch (event.subject()) {
            case FeedEvent.Subject.Discussion discussion ->
                fromHome(event.repo(), discussion.number(), Optional.empty(), Screen.FEED);
            case FeedEvent.Subject.Item item -> openDetail(event.repo(), item.number(), item.pull(), Screen.FEED);
            case FeedEvent.Subject.Release release -> openRelease(event.repo(), release.id(), Screen.FEED);
            case FeedEvent.Subject.Commits commits -> {
                Effect repository = openOverview(event.repo(), Screen.FEED);
                yield new Effect.Batch(List.of(repository, openHistory(commits.ref())));
            }
            case FeedEvent.Subject.Repository repository -> openOverview(repository.repo(), Screen.FEED);
            case FeedEvent.Subject.Deleted deleted ->
                feedNote(Note.info("The " + deleted.what() + " was deleted: there is nothing to open"));
            case FeedEvent.Subject.Page _ ->
                feedNote(Note.info("gh-luna has no screen for this: o opens it in your browser"));
        };
    }

    private Effect feedNote(Note note) {
        setFeed(state.feed().withNote(Optional.of(note)));
        return Effect.NONE;
    }

    private Effect openSelectedRepository(Optional<RepoRef> repo) {
        if (repo.isEmpty()) return Effect.NONE;
        if (changeRunsInOpenRepo()) {
            showNote(Note.refused(WAIT));
            return Effect.NONE;
        }
        return openOverview(repo.get(), state.screen());
    }

    /** Opens the overview of {@code repo}, in place of the open repository. Esc goes back to {@code from}. */
    private Effect openOverview(RepoRef repo, Screen from) {
        PickerState picker = state.picker();
        state = new AppState(
                Screen.REPOSITORY,
                from,
                OpenRepo.of(repo, localClone(repo), cloneRoot),
                picker,
                state.dashboard(),
                state.inbox(),
                state.feed(),
                state.search(),
                KeyHelp.CLOSED);
        return reloadRepo();
    }

    public Effect onFeed(long requestId, List<FeedEvent> events) {
        return onFeed(requestId, events, Feed.POLL_INTERVAL);
    }

    /** The events GitHub listed; the next read waits {@code interval}, as GitHub asks. */
    public Effect onFeed(long requestId, List<FeedEvent> events, Duration interval) {
        if (requestId != state.feed().requestId()) {
            return Effect.NONE;
        }
        setFeed(state.feed().withEvents(events, now()));
        return waitFeed(interval);
    }

    /** GitHub answered that no event arrived since the last read. */
    public Effect onFeedUnchanged(long requestId, Duration interval) {
        return onFeedUnchanged(requestId, List.of(), interval);
    }

    /**
     * As {@link #onFeedUnchanged(long, Duration)}, with the events of the last read of the same source: a feed that
     * switched source and back has no rows left, so they come from those events.
     */
    public Effect onFeedUnchanged(long requestId, List<FeedEvent> known, Duration interval) {
        if (requestId != state.feed().requestId()) {
            return Effect.NONE;
        }
        if (state.feed().groups().isEmpty()) {
            return onFeed(requestId, known, interval);
        }
        setFeed(state.feed().unchanged(now()));
        return waitFeed(interval);
    }

    /**
     * The titles the events lack, read after them; none when GitHub refused them. Those of an older read are kept too:
     * an item has the same title in every read, and one that finds no new event does not ask for them again.
     */
    public void onFeedTitles(long requestId, Map<String, String> titles) {
        Feed feed = state.feed();
        setFeed(requestId == feed.requestId() ? feed.withTitles(titles) : feed.withOlderTitles(titles));
    }

    /** GitHub could not list the events: the next read still comes, after the last interval GitHub named. */
    public Effect onFeedFailure(long requestId, String message) {
        if (requestId != state.feed().requestId()) {
            return Effect.NONE;
        }
        setFeed(state.feed().withFailure(message, now()));
        return waitFeed(state.feed().interval());
    }

    /** No token to ask with: nothing is read again until {@code r}, or until the feed is shown again. */
    public void onFeedSignIn(long requestId) {
        if (requestId == state.feed().requestId()) {
            setFeed(state.feed().needingSignIn(now()).due());
        }
    }

    /**
     * Starts the wait before the next read. GitHub asks pollers to wait {@code X-Poll-Interval} between two reads, so a
     * read never comes sooner, whatever the user does meanwhile, except {@code r}.
     */
    private Effect waitFeed(Duration interval) {
        long id = nextId();
        setFeed(state.feed().waiting(id, interval));
        return new Effect.WaitFeed(id, interval);
    }

    /**
     * The wait before the next read is over: the feed is read again while it is on screen. A hidden feed is not read; it
     * is read as soon as it shows again (see {@link #withFeedShown}).
     */
    public Effect onFeedDue(long waitId) {
        Feed feed = state.feed();
        if (waitId != feed.waitId()) {
            return Effect.NONE;
        }
        setFeed(feed.due());
        return state.screen() == Screen.FEED && !feed.loading() ? loadFeed() : Effect.NONE;
    }

    // Fork and delete, on the repository list and the overview

    /** The repository under the cursor of the list, when a row of one is selected and no dialog is open. */
    private Optional<Entry> pickedRepository() {
        PickerState picker = state.picker();
        if (state.helpVisible() || picker.context().open() || picker.filtering()) {
            return Optional.empty();
        }
        return picker.selected();
    }

    /**
     * The key n on the list and the overview: forks {@code repo} into the user's account or one of their organisations,
     * chosen in a popup. A repository the user owns is refused.
     */
    private Effect proposeFork(RepoRef repo) {
        Optional<String> login = state.picker().login();
        RepoAction popup;
        if (login.isEmpty()) {
            popup = RepoAction.Fork.refused(repo, "Sign in first: GitHub has not said who you are yet");
        } else if (repo.owner().equalsIgnoreCase(login.get())) {
            popup = RepoAction.Fork.refused(repo, repo.fullName() + " is already yours: there is nothing to fork");
        } else {
            List<String> organisations = state.picker()
                    .owners()
                    .map(RepoListing.Owners::organisations)
                    .orElse(List.of());
            popup = RepoAction.Fork.choosing(repo, login.get(), organisations);
        }
        state = state.withRepoAction(Optional.of(popup));
        return Effect.NONE;
    }

    /** The key n on the overview of a repository {@link RepoPlan#forkable} allows: the fork popup, as on the list. */
    private Effect proposeOpenFork() {
        setOpen(state.open().withProposed(Optional.empty()).withNote(Optional.empty()));
        return proposeFork(state.open().repo());
    }

    /**
     * The keys s, x, a and v on the list: a change on the marked repositories, or on the one under the cursor, as
     * {@link ListPlan} plans it. A refusal shows in the popup, with the reason; a fork deletion first asks GitHub for the
     * forks' open pull requests.
     */
    private Effect proposeList(ListPlan.Key key) {
        PickerState picker = state.picker();
        if (state.helpVisible() || picker.context().open() || picker.filtering()) {
            return Effect.NONE;
        }
        return ListPlan.of(picker, key).map(this::openBulk).orElse(Effect.NONE);
    }

    private Effect openBulk(ListPlan.Plan plan) {
        if (plan instanceof ListPlan.Plan.Refuse refuse) {
            return setRepoAction(
                    Optional.of(RepoAction.Bulk.refused(refuse.change(), refuse.targets(), refuse.reason())));
        }
        RepoAction.Bulk bulk = RepoAction.Bulk.asking(plan.change(), plan.targets());
        if (plan.change() != RepoAction.Change.DELETE_FORKS) {
            return setRepoAction(Optional.of(bulk));
        }
        long id = nextId();
        setRepoAction(Optional.of(bulk.checking(id)));
        return new Effect.CheckForks(
                id, plan.targets().stream().map(RepoAction.Target::repo).toList());
    }

    /**
     * The key x on the overview of a clone whose repository GitHub no longer has: deletes the clone from the disk, once
     * its name is typed. The popup says what the clone holds that exists nowhere else.
     */
    private Effect proposeDeleteClone() {
        OpenRepo open = state.open();
        if (open.running().isPresent()) {
            setOpen(open.withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        Optional<String> refusal = RepoPlan.deleteCloneRefusal(open, state.picker());
        RepoAction popup = refusal.isPresent()
                ? RepoAction.Delete.refused(open.repo(), refusal.get())
                : RepoAction.Delete.askingClone(open.repo(), open.path().orElseThrow(), RepoPlan.cloneLosses(open));
        state = state.withRepoAction(Optional.of(popup));
        return Effect.NONE;
    }

    /**
     * The key x on the overview of the user's own fork: deletes it on GitHub, as x on the list does, once its name is
     * typed. Anything else is refused in the popup, with the reason.
     */
    private Effect proposeDeleteOpenFork() {
        OpenRepo open = state.open();
        if (open.proposed().isPresent()) {
            return Effect.NONE;
        }
        Optional<String> refusal =
                RepoPlan.deleteForkRefusal(open, state.picker().login());
        List<RepoAction.Target> targets = List.of(RepoAction.Target.of(open.repo()));
        return openBulk(refusal.<ListPlan.Plan>map(
                        reason -> new ListPlan.Plan.Refuse(RepoAction.Change.DELETE_FORKS, targets, reason))
                .orElseGet(() -> new ListPlan.Plan.Propose(RepoAction.Change.DELETE_FORKS, targets)));
    }

    /** The fork or delete popup takes the keys while it is open. Esc waits while the change runs. */
    private Effect repoActionCommand(RepoAction action, Command command) {
        if (command == Command.QUIT && !state.typingRepoName()) {
            return Effect.QUIT;
        }
        if (action.running().isPresent()) {
            return Effect.NONE;
        }
        if (action.finished()) {
            return command == Command.CLOSE_OVERLAY || command == Command.OPEN
                    ? setRepoAction(Optional.empty())
                    : Effect.NONE;
        }
        return switch (action) {
            case RepoAction.Fork fork ->
                switch (command) {
                    case MOVE_UP -> setRepoAction(Optional.of(fork.moved(-1)));
                    case MOVE_DOWN -> setRepoAction(Optional.of(fork.moved(1)));
                    case CLOSE_OVERLAY -> setRepoAction(Optional.empty());
                    case OPEN -> {
                        long id = nextId();
                        setRepoAction(Optional.of(fork.started(id)));
                        yield new Effect.CreateFork(id, fork.repo(), fork.target(), fork.organisation());
                    }
                    default -> Effect.NONE;
                };
            case RepoAction.Delete delete ->
                switch (command) {
                    case BACKSPACE ->
                        delete.typed().isEmpty()
                                ? Effect.NONE
                                : setRepoAction(Optional.of(delete.withTyped(erasedFrom(delete.typed()))));
                    case CLOSE_OVERLAY -> setRepoAction(Optional.empty());
                    case OPEN -> {
                        if (!delete.confirmed()) {
                            yield Effect.NONE;
                        }
                        long id = nextId();
                        setRepoAction(Optional.of(delete.started(id)));
                        yield new Effect.DeleteClone(
                                id,
                                delete.repo(),
                                delete.folder().orElseThrow(),
                                state.open().root());
                    }
                    default -> Effect.NONE;
                };
            case RepoAction.Bulk bulk -> bulkCommand(bulk, command);
        };
    }

    /** Tab includes the forks with open pull requests, or leaves them out again; Enter starts once confirmed. */
    private Effect bulkCommand(RepoAction.Bulk bulk, Command command) {
        return switch (command) {
            case BACKSPACE ->
                bulk.typing() && !bulk.typed().isEmpty()
                        ? setRepoAction(Optional.of(bulk.withTyped(erasedFrom(bulk.typed()))))
                        : Effect.NONE;
            case COMPLETE, NEXT_TAB ->
                !bulk.waitingForChecks() && bulk.blockedCount() > 0
                        ? setRepoAction(Optional.of(bulk.toggledBlocked()))
                        : Effect.NONE;
            case CLOSE_OVERLAY -> setRepoAction(Optional.empty());
            case OPEN -> {
                if (!bulk.confirmed()) {
                    yield Effect.NONE;
                }
                long id = nextId();
                setRepoAction(Optional.of(bulk.started(id)));
                yield new Effect.ChangeRepos(
                        id,
                        bulk.change(),
                        bulk.chosen(),
                        state.picker().root(),
                        state.picker().login().orElse(""),
                        bulk.includeBlocked());
            }
            default -> Effect.NONE;
        };
    }

    /** GitHub's answer about one fork's open pull requests, while the delete popup that asked is still open. */
    public Effect onForkChecked(long requestId, RepoRef fork, OpenPulls pulls, Optional<String> error) {
        state.repoAction()
                .filter(RepoAction.Bulk.class::isInstance)
                .map(RepoAction.Bulk.class::cast)
                .filter(bulk -> bulk.checking().filter(id -> id == requestId).isPresent())
                .ifPresent(bulk -> setRepoAction(Optional.of(bulk.checked(fork, new RepoAction.Check(pulls, error)))));
        return Effect.NONE;
    }

    /** What one repository of a running bulk change came to: the popup shows it at once. */
    public Effect onRepoChangeStep(long requestId, RepoRef repo, boolean ok, String message) {
        state.repoAction()
                .filter(RepoAction.Bulk.class::isInstance)
                .map(RepoAction.Bulk.class::cast)
                .filter(bulk -> bulk.running().filter(id -> id == requestId).isPresent())
                .ifPresent(bulk -> setRepoAction(Optional.of(bulk.reached(repo, new Note(ok, message)))));
        return Effect.NONE;
    }

    /**
     * A bulk change has ended: the repositories it changed are unmarked, a failed one stays marked to try again, and the
     * list is read again to show the change. A deleted clone leaves its overview; an open repository it changed is read
     * again.
     */
    private Effect bulkDone(RepoAction.Bulk bulk) {
        List<RepoRef> changed = bulk.results().stream()
                .filter(done -> done.note().ok())
                .map(RepoAction.Done::repo)
                .toList();
        if (changed.isEmpty()) {
            return Effect.NONE;
        }
        PickerState picker = state.picker();
        setPicker(picker.withMarked(
                picker.marked().stream().filter(repo -> !changed.contains(repo)).toList()));
        OpenRepo open = state.open();
        boolean onIt = open != null && changed.contains(open.repo());
        if (bulk.change() == RepoAction.Change.DELETE_CLONES) {
            Set<Path> deleted = bulk.targets().stream()
                    .filter(target -> changed.contains(target.repo()))
                    .flatMap(target -> target.folder().stream())
                    .collect(Collectors.toSet());
            // The clone of a fork is its parent's too: whichever of them is open loses it
            if (open != null && open.path().filter(deleted::contains).isPresent()) {
                state = state.withOpen(open.withPath(Optional.empty()).withGit(Optional.empty()));
                if (state.screen() == Screen.REPOSITORY) {
                    state = state.withScreen(Screen.PICKER, Screen.PICKER);
                }
            }
            setPicker(state.picker().withoutClones(deleted));
            return reloadList();
        }
        if (bulk.change() == RepoAction.Change.DELETE_FORKS) {
            PickerState shown = state.picker();
            setPicker(shown.withSearch(shown.search().without(changed)).anchoredTo(shown));
        }
        if (onIt && state.screen() == Screen.REPOSITORY) {
            return new Effect.Batch(List.of(reloadList(), reloadRepo()));
        }
        return reloadList();
    }

    /** What GitHub answered a fork or a delete. After a change, the list is read again to show it. */
    public Effect onRepoActionDone(long requestId, boolean ok, String message) {
        Optional<RepoAction> action = state.repoAction()
                .filter(open -> open.running().filter(id -> id == requestId).isPresent());
        if (action.isEmpty()) {
            return Effect.NONE;
        }
        Note note = new Note(ok, message);
        RepoAction done = switch (action.get()) {
            case RepoAction.Fork fork -> fork.done(note);
            case RepoAction.Delete delete -> delete.done(note);
            case RepoAction.Bulk bulk -> bulk.done(note);
        };
        state = state.withRepoAction(Optional.of(done));
        if (done instanceof RepoAction.Bulk bulk) {
            return bulkDone(bulk);
        }
        if (ok && done instanceof RepoAction.Delete delete && delete.folder().isPresent()) {
            return cloneDeleted(delete.repo(), delete.folder().get());
        }
        return ok ? reloadList() : Effect.NONE;
    }

    /** The clone is gone from the disk: the repository list takes its place, read again without it. */
    private Effect cloneDeleted(RepoRef repo, Path clone) {
        OpenRepo open = state.open();
        if (open != null && open.repo().equals(repo) && open.path().equals(Optional.of(clone))) {
            state = state.withOpen(open.withPath(Optional.empty()).withGit(Optional.empty()));
        }
        state = state.withScreen(Screen.PICKER, Screen.PICKER);
        setPicker(state.picker().withoutClones(Set.of(clone)));
        return reloadList();
    }

    private Effect setRepoAction(Optional<RepoAction> value) {
        state = state.withRepoAction(value);
        return Effect.NONE;
    }

    static boolean isLoginCharacter(int codePoint) {
        return (codePoint >= 'a' && codePoint <= 'z')
                || (codePoint >= 'A' && codePoint <= 'Z')
                || (codePoint >= '0' && codePoint <= '9')
                || codePoint == '-'
                || codePoint == '.'
                || codePoint == '_';
    }

    private void setPicker(PickerState picker) {
        state = state.withPicker(picker);
    }

    // Coding agents

    /** The keys of a repository that its agents tab leaves alone: any other would act on what is not on screen. */
    private static boolean leftToRepository(Command command) {
        return switch (command) {
            case QUIT,
                    CLOSE_OVERLAY,
                    TOGGLE_HELP,
                    NEXT_TAB,
                    PREVIOUS_TAB,
                    TAB_OVERVIEW,
                    TAB_PULLS,
                    TAB_ISSUES,
                    TAB_ACTIONS,
                    TAB_RELEASES,
                    TAB_DISCUSSIONS,
                    SHOW_DASHBOARD,
                    SHOW_INBOX,
                    SHOW_PICKER,
                    PUSH,
                    SECURITY,
                    WATCH,
                    OPEN_BROWSER,
                    START_FILTER,
                    SORT,
                    COMPLETE,
                    BACKSPACE -> true;
            default -> false;
        };
    }

    /** The agents screen: its own keys, then those every screen has. */
    private Effect agentsCommand(Command command, int pageRows) {
        Optional<Effect> taken = agents.agentsCommand(command, pageRows);
        if (taken.isPresent()) {
            return taken.get();
        }
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case SHOW_DASHBOARD -> showDashboard();
            case SHOW_INBOX -> showInbox();
            case FORKS -> showFeed();
            case SHOW_PICKER, PUSH -> showPicker();
            case NEXT_TAB -> cycleTab(true);
            case PREVIOUS_TAB -> cycleTab(false);
            case TOGGLE_HELP -> {
                state = state.withHelp(KeyHelp.opened());
                yield Effect.NONE;
            }
            case OPEN_BROWSER -> openInBrowser();
            case START_FILTER -> startFilter();
            case SORT -> sort();
            case COMPLETE -> complete();
            case BACKSPACE -> backspace();
            default -> Effect.NONE;
        };
    }

    /** Another screen, under what may be over all of them: an answer of GitHub never closes the doctor or the quit question. */
    private void showScreen(Screen screen, Screen home, OpenRepo open) {
        state = new AppState(
                        screen,
                        home,
                        open,
                        state.picker(),
                        state.dashboard(),
                        state.inbox(),
                        state.feed(),
                        state.search(),
                        KeyHelp.CLOSED)
                .withQuitAsked(state.quitAsked())
                .withDoctor(state.doctor());
    }

    private static OpenRepo withoutOpeningNote(OpenRepo left) {
        // The note said it was opening: it would still say so once Esc comes back
        if (left.work().popup().orElse(null) instanceof RepoPopup.ReleasePage page) {
            left = left.withWork(left.work().withPopup(Optional.of(page.withNote(Optional.empty()))));
        } else if (left.work().popup().orElse(null) instanceof SecurityPopup security) {
            left = left.withWork(left.work()
                    .withPopup(Optional.of(
                            security.withPage(security.page().map(page -> page.withNote(Optional.empty()))))));
        }
        left = left.withWork(left.work()
                        .withDiscussion(left.work().discussion().map(screen -> screen.withNote(Optional.empty()))))
                .withNote(Optional.empty());
        return left;
    }
}

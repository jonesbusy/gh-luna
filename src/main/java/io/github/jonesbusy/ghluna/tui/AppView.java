package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.dialog;
import static dev.tamboui.toolkit.Toolkit.panel;
import static dev.tamboui.toolkit.Toolkit.row;
import static dev.tamboui.toolkit.Toolkit.spacer;
import static dev.tamboui.toolkit.Toolkit.sparkline;
import static dev.tamboui.toolkit.Toolkit.stack;
import static dev.tamboui.toolkit.Toolkit.text;

import dev.tamboui.layout.Padding;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;
import dev.tamboui.text.CharWidth;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.text.Text;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.Column;
import dev.tamboui.toolkit.elements.DialogElement;
import dev.tamboui.toolkit.elements.Panel;
import dev.tamboui.widgets.syntax.SyntaxTheme;
import dev.tamboui.widgets.syntax.TokenType;
import io.github.jonesbusy.ghluna.git.BranchDeletion;
import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.FileChange;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.git.GitRemote;
import io.github.jonesbusy.ghluna.git.GitSetting;
import io.github.jonesbusy.ghluna.git.GitStash;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.git.GrepMatch;
import io.github.jonesbusy.ghluna.git.TagDeletion;
import io.github.jonesbusy.ghluna.github.ActionsClient;
import io.github.jonesbusy.ghluna.github.ActivityClient;
import io.github.jonesbusy.ghluna.github.Association;
import io.github.jonesbusy.ghluna.github.AuthorCount;
import io.github.jonesbusy.ghluna.github.Blame;
import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.BranchPull;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.CodeMatches;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.CommitText;
import io.github.jonesbusy.ghluna.github.Comparison;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.Family;
import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FeedSource;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.FoundRepos;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.IssueTemplate;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.LinkedBranch;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.LockReason;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.Notification;
import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.Reaction;
import io.github.jonesbusy.ghluna.github.ReactionTally;
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.RepoSettings;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.ReviewEvent;
import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.github.Reviewers;
import io.github.jonesbusy.ghluna.github.RunApproval;
import io.github.jonesbusy.ghluna.github.RunArtifact;
import io.github.jonesbusy.ghluna.github.RunJob;
import io.github.jonesbusy.ghluna.github.SavedReply;
import io.github.jonesbusy.ghluna.github.Signature;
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
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.repo.CloneFinder;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import io.github.jonesbusy.ghluna.tui.PickerState.Context;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A pure function of state, size and theme: no I/O, no mutation.
 *
 * <p>The screen is a header band holding the tab strip that Tab moves along, a body of tiles, and a status bar of key
 * chips. The tile that holds the selection has the accent border; the others stay quiet.
 */
public final class AppView {

    /** Below this size the screen shows a "too small" message instead of a broken layout. */
    public static final int MIN_WIDTH = 60;

    public static final int MIN_HEIGHT = 16;

    /** Rows outside the body: the header band and the status bar. */
    static final int CHROME_ROWS = 2;

    /** Rows of a tile that are not content: the two borders. */
    static final int TILE_ROWS = 2;

    /** Columns of a tile that are not content: two borders and one column of padding each side. */
    static final int TILE_COLUMNS = 4;

    /** Rows above the repository list in the picker: the context tile (up to 4 lines and borders) and the list border. */
    static final int PICKER_HEAD_ROWS = 8;

    /** Rows of the scope dialog that are not options: border (2), login field, blank, hints. */
    static final int DIALOG_CHROME_ROWS = 6;
    /** Wide enough for "recently updated (default) ✓" with the marker, the border and room to spare. */
    private static final int SORT_DIALOG_WIDTH = 40;

    /** The detail tile of the selected item: title, facts, link, and the borders. */
    static final int DETAIL_ROWS = 3 + TILE_ROWS;

    /** Items a dashboard group shows while the selection is in another group. */
    static final int PEEK_ROWS = 3;

    /** From this width the overview puts its two fact tiles side by side, and the README beside the files. */
    static final int WIDE = 100;

    /** Lines of the clone's fact tile on the overview: its path, branch and changes. */
    private static final int CLONE_LINES = 3;

    /** Lines GitHub's fact tile always has: fork, default branch and topics. The licence and the website may follow. */
    private static final int GITHUB_LINES = 3;

    /** Rows of the graph of commits, from WIDE: the tile takes the room the clone's shorter tile leaves, if larger. */
    private static final int GRAPH_ROWS = 2;

    /** Rows the files keep under the facts for the commits of the year to show: on a lower terminal they go first. */
    private static final int MIN_FILE_ROWS = 3;

    /** A graph of commits with fewer bars says too little: only the total shows. */
    private static final int MIN_BARS = 12;

    /** Rows the repository's description may take over the fact tiles: a longer one is cut. */
    private static final int DESCRIPTION_ROWS = 3;

    /** Rows of the checks tile before the list is cut short: the first ones are the ones that need attention. */
    private static final int MAX_CHECK_ROWS = 5;

    private static final int NUMBER_WIDTH = 7;
    private static final int AGE_WIDTH = 4;
    private static final int LABEL_WIDTH = 10;
    private static final int MIN_TITLE_WIDTH = 12;

    /** The fewest title cells left beside the assignee column: on a narrower row the title wins. */
    private static final int MIN_ASSIGNED_TITLE = 20;

    /** The review column: a symbol, the longest word ({@code awaiting} or {@code approved}) and a space. */
    private static final int REVIEW_WIDTH = 11;

    /** The checks column of the pull request lists without the count: the mark and a space. */
    private static final int CHECKS_MARK_WIDTH = 2;

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM-dd");
    private static final DateTimeFormatter UPDATED_AT = DateTimeFormatter.ofPattern("HH:mm");

    private final Theme theme;
    private final String version;
    private final Clock clock;
    private final AgentView agentView;
    private final SecurityView securityView;
    private final DiscussionView discussionView;
    private final ProfileView profileView;

    /** Where the keys type in the input on screen: a view draws one frame, so each frame with a caret has its own. */
    private final Caret caret;

    public AppView(Theme theme, String version) {
        this(theme, version, Clock.systemDefaultZone());
    }

    /** The clock sets the ages shown next to items, so tests pass a fixed one. */
    public AppView(Theme theme, String version, Clock clock) {
        this(theme, version, clock, Caret.END);
    }

    private AppView(Theme theme, String version, Clock clock, Caret caret) {
        this.caret = caret;
        this.theme = theme;
        this.version = version;
        this.clock = clock;
        this.agentView = new AgentView(theme, this);
        this.securityView = new SecurityView(theme, this);
        this.discussionView = new DiscussionView(theme, this);
        this.profileView = new ProfileView(theme, this);
    }

    /** Columns of comment text in the comment popup: the popup, less its borders and a space each side. */
    static int readerTextWidth(int width) {
        return readerWidth(width) - 4;
    }

    /** Columns of text in the description editor: one less than the reader, so the cursor fits after a full row. */
    static int bodyTextWidth(int width) {
        return readerTextWidth(width) - 1;
    }

    static int readerWidth(int width) {
        return Math.min(width - 4, 100);
    }

    /** Rows of comment text in the comment popup: the popup, less its borders, the author line and the key line. */
    static int readerRows(int height) {
        return Math.max(1, height - 2 - 4);
    }

    public static int pageRows(int height) {
        return Math.max(1, height - CHROME_ROWS - PICKER_HEAD_ROWS);
    }

    /** The whole screen for {@code state}, with every control character from outside removed before it is drawn. */
    public Element render(AppState state, int width, int height) {
        AppView view = state.caret().equals(caret) ? this : new AppView(theme, version, clock, state.caret());
        return new Scrubbed(view.screen(state, width, height));
    }

    private Element screen(AppState state, int width, int height) {
        if (width < MIN_WIDTH || height < MIN_HEIGHT) {
            return tooSmall(width, height);
        }
        // A stack merge on GitHub and an agent's run take one row each above the status bar, on every screen, until
        // their result is read
        List<Line> running = new ArrayList<>();
        if (state.profile() != null) {
            Element profile = column(
                    profileView.screen(state.profile(), width, height),
                    statusBar(state, width, hintsFor(state, width)));
            boolean covered =
                    state.quitAsked() || state.helpVisible() || state.doctor().isPresent();
            return covered ? overlays(state, profile, width, height, Instant.now(clock)) : profile;
        }
        state.stackMerge().ifPresent(merge -> running.add(stackMergeLine(merge, width)));
        Instant now = Instant.now(clock);
        if (state.screen() != Screen.AGENTS) {
            state.agents()
                    .reported()
                    .ifPresent(run ->
                            running.add(agentView.agentLine(run, state.agents().unseen(), width, now)));
        }
        int bodyRows = height - CHROME_ROWS - running.size();
        int inner = width - TILE_COLUMNS;
        Element body = switch (state.screen()) {
            case SEARCH -> search(state.search(), bodyRows, inner, now);
            case DASHBOARD -> dashboard(state.dashboard(), state.authorCount(), bodyRows, inner, now);
            case INBOX -> inbox(state.inbox(), bodyRows, inner, now);
            case FEED -> feed(state.feed(), bodyRows, inner, now);
            case PICKER -> picker(state.picker(), bodyRows, inner);
            case REPOSITORY -> repository(state, bodyRows, width, now);
            case PROFILE -> throw new IllegalStateException();
            case AGENTS -> agentView.agentsScreen(state.agentRuns(), bodyRows, inner, now);
        };
        List<Element> parts = new ArrayList<>(List.of(header(state, width), body));
        running.forEach(line -> parts.add(lineElement(line)));
        List<KeyMap.Hint> hints = hintsFor(state, width);
        parts.add(statusBar(state, width, hints));
        Element screen = column(parts.toArray(Element[]::new));
        // The agent popup covers what is under it, and only the doctor and the quit question go over it
        if (state.agents().popup().isPresent()) {
            AppState under = state.withQuitAsked(false).withDoctor(Optional.empty());
            Element shown = stack(
                    overlays(under, screen, width, height, now),
                    agentView.agentDialog(state, state.agents().popup().get(), width, height, now, hints));
            if (state.doctor().isPresent()) {
                shown = stack(shown, doctorDialog(state.doctor().get(), width, height, now));
            }
            return state.quitAsked() ? stack(shown, quitDialog(state, width)) : shown;
        }
        return overlays(state, screen, width, height, now);
    }

    /** The popups and dialogs over {@code screen}, at most one of each kind, in the order they cover each other. */
    private Element overlays(AppState state, Element screen, int width, int height, Instant now) {
        if (state.jump().isPresent()) {
            Element viewer = switch (state.jump().get()) {
                case CodeJump.File f ->
                    fileDialog(
                            f.file(),
                            f.links(),
                            RepoWork.initial(),
                            width,
                            height,
                            now,
                            f,
                            state.screen() == Screen.SEARCH);
                case CodeJump.Diff d ->
                    diffDialog(
                            d.search(),
                            d.diff(),
                            " " + d.repo() + " · " + d.diff().commit().get().shortSha(),
                            " " + fit(d.diff().commit().get().headline(), Math.max(8, readerWidth(width) - 8)) + " ",
                            List.of("↑↓ line", "space range", "o browser", "y copy sha", "←→ file", "esc back"),
                            true,
                            "Reading commit",
                            width,
                            height);
                case CodeJump jump ->
                    popup(
                                    " GitHub ",
                                    List.of(
                                            lineElement(
                                                    jump instanceof CodeJump.Failed failed
                                                            ? failure(failed.message())
                                                            : pending("Reading from GitHub")),
                                            lineElement(line(" o browser · esc back", theme.label()))))
                            .width(readerWidth(width))
                            .length(4);
            };
            return stack(screen, viewer);
        }
        // The doctor opens over anything, even the help: only the quit question goes over it
        if (state.doctor().isPresent()) {
            Element doctor = doctorDialog(state.doctor().get(), width, height, now);
            return state.quitAsked() ? stack(screen, doctor, quitDialog(state, width)) : stack(screen, doctor);
        }
        if (state.helpVisible()) {
            return stack(screen, help(state.help(), width, height));
        }
        if (state.quitAsked()) {
            return stack(screen, quitDialog(state, width));
        }
        if (state.repoAction().isPresent()) {
            return stack(screen, repoActionDialog(state.repoAction().get(), width, height));
        }
        Optional<Element> confirm = confirmDialog(state, width, height);
        if (confirm.isPresent()) {
            return stack(screen, confirm.get());
        }
        if (state.discussionPopup().isPresent()) {
            var discussion = state.open().work().discussion().orElseThrow();
            return stack(
                    screen,
                    switch (state.discussionPopup().get()) {
                        case PullPopup.Title title -> titleDialog(title, discussion.number(), discussion.note(), width);
                        case PullPopup.Lock lock -> lockDialog(lock, discussion.number(), width);
                        case PullPopup.Labels labels -> labelDialog(labels, discussion.number(), width, height, true);
                        case PullPopup.Body body ->
                            bodyDialog(
                                    body,
                                    discussion.number(),
                                    discussion.note(),
                                    state.completionOffer(),
                                    width,
                                    height);
                        case PullPopup.Moderate menu -> moderateDialog(menu, discussion.number(), width);
                        case PullPopup.Compose compose ->
                            composeDialog(
                                    compose,
                                    discussion.number(),
                                    discussion.note(),
                                    state.open().textLinks(),
                                    state.completionOffer(),
                                    width,
                                    height);
                        case PullPopup.React react -> reactDialog(react, discussion.number(), width);
                        default -> throw new IllegalStateException("Unknown discussion popup");
                    });
        }
        if (state.upstream().isPresent()) {
            return stack(
                    screen,
                    upstreamDialog(
                            state.upstream().get(),
                            state.picker().login(),
                            state.picker().organisations(),
                            width,
                            height));
        }
        if (state.sortMenu().isPresent()) {
            // The orders of the security popup's alerts open over it, which stays in sight
            if (state.repoPopup().orElse(null) instanceof SecurityPopup security) {
                return stack(
                        screen,
                        securityView.securityDialog(security, state.open(), width, height, now),
                        sortDialog(state.sortMenu().get(), height));
            }
            return stack(screen, sortDialog(state.sortMenu().get(), height));
        }
        if (state.screen() == Screen.FEED && state.feed().choosing().isPresent()) {
            return stack(screen, sourceDialog(state.feed(), state.picker().organisations(), height));
        }
        if (state.choosingContext()) {
            return stack(screen, contextDialog(state, height));
        }
        if (state.reader().isPresent()) {
            return withTextLinksList(
                    stack(
                            screen,
                            readerDialog(
                                    state.reader().get(),
                                    state.open(),
                                    state.open().work().detailOpen(),
                                    width,
                                    height,
                                    now)),
                    state,
                    width,
                    height);
        }
        if (state.detailPopup().isPresent()) {
            DetailScreen detail = state.open().work().detail().orElseThrow();
            return stack(
                    screen,
                    detailPopup(
                            state.detailPopup().get(),
                            detail,
                            state.open(),
                            state.agents(),
                            state.completionOffer(),
                            width,
                            height));
        }
        if (state.bulkLabels().isPresent()) {
            return stack(screen, bulkLabelDialog(state.bulkLabels().get(), width, height));
        }
        if (state.repoPopup().isPresent()) {
            Element popup = stack(
                    screen,
                    switch (state.repoPopup().get()) {
                        case RepoPopup.Branches branches ->
                            branchDialog(branches, state.agents(), state.open(), width, height, now);
                        case RepoPopup.File file ->
                            fileDialog(
                                    file,
                                    state.open().links(file.path(), file.commit()),
                                    state.open().work(),
                                    width,
                                    height,
                                    now);
                        case RepoPopup.Changes changes ->
                            localDiffDialog(state.open().work().textSearch(), changes, width, height);
                        case RepoPopup.History history ->
                            historyDialog(
                                    state.open().work().textSearch(),
                                    history,
                                    state.open().path().isPresent(),
                                    width,
                                    height);
                        case RepoPopup.GitDetails details -> gitDetailsDialog(details, width, height, now);
                        case RepoPopup.CommitActivity activity -> commitActivityDialog(activity, width, height);
                        case RepoPopup.CloneGraph clone ->
                            clone.picking().isPresent()
                                    ? refPickerDialog(clone, clone.picking().get(), width, height)
                                    : cloneGraphDialog(
                                            state.open().work().textSearch(),
                                            clone,
                                            RepoPlan.defaultBranch(state.open()).isPresent(),
                                            width,
                                            height);
                        case RepoPopup.ReleaseBase pick -> releaseBaseDialog(pick, width, height);
                        case RepoPopup.Compare compare ->
                            compareDialog(state.open().work().textSearch(), compare, width, height);
                        case RepoPopup.GitHubBranches branches -> gitHubBranchesDialog(branches, width, height);
                        case RepoPopup.Tags tags -> tagsDialog(tags, width, height, now);
                        case RepoPopup.Topics topics ->
                            topicsDialog(topics, state.open().repo(), width, height);
                        case RepoPopup.Settings settings ->
                            settingsDialog(settings, state.open().repo(), width, height);
                        case RepoPopup.FindFile find -> findFileDialog(find, width, height);
                        case RepoPopup.Search search -> searchDialog(search, width, height);
                        case RepoPopup.NewTag tag -> newTagDialog(tag, state.open(), width, height);
                        case RepoPopup.CommitCompose compose -> commitComposeDialog(compose, width, height);
                        case RepoPopup.Rewrite rewrite -> rewriteDialog(rewrite, width, height);
                        case RepoPopup.Discard plan -> discardDialog(plan, width, height);
                        case RepoPopup.Commit commit -> commitDialog(commit, state.open(), width, height);
                        case RepoPopup.NewPull pull -> newPullDialog(pull, state.completionOffer(), width, height);
                        case RepoPopup.NewIssue issue ->
                            newIssueDialog(issue, state.open().repo(), state.completionOffer(), width, height);
                        case RepoPopup.Workflows workflows -> workflowsDialog(workflows, state.open(), width, height);
                        case RepoPopup.Categories categories ->
                            discussionView.categories(
                                    categories,
                                    state.open().work().discussions().scope(),
                                    width,
                                    height);
                        case RepoPopup.Run run ->
                            run.log().isPresent()
                                    ? logDialog(
                                            state.open().work().textSearch(),
                                            run.log().get(),
                                            jobOffered(state),
                                            width,
                                            height)
                                    : run.stepsShown()
                                            ? runStepsDialog(run, width, height, now)
                                            : runDialog(run, width, height, now);
                        case RepoPopup.Dispatch dispatch -> dispatchDialog(dispatch, width, height);
                        case RepoPopup.ApproveRun approve -> approveRunDialog(approve, width);
                        case RepoPopup.Rerun rerun -> rerunDialog(rerun, width);
                        case RepoPopup.CancelRun cancel -> cancelRunDialog(cancel, width);
                        case RepoPopup.Watch watch ->
                            watchDialog(watch, state.open().repo(), width);
                        case SecurityPopup security ->
                            security.dismissal().isPresent()
                                    ? stack(
                                            securityView.securityDialog(security, state.open(), width, height, now),
                                            securityView.dismissalDialog(
                                                    security.dismissal().get(),
                                                    state.open().repo(),
                                                    width))
                                    : securityView.securityDialog(security, state.open(), width, height, now);
                        case RepoPopup.ReleasePage page ->
                            releaseDialog(
                                    page, state.open().textLinks(), state.open().work(), width, height, now);
                        case RepoPopup.DefaultBranch choice -> defaultBranchDialog(choice, width);
                        case RepoPopup.PushTarget target -> pushTargetDialog(target, width, height);
                        case RepoPopup.Stashes stashes ->
                            stashes.diff().isPresent()
                                    ? diffDialog(
                                            state.open().work().textSearch(),
                                            stashes.diff().get(),
                                            " "
                                                    + stashes.selected()
                                                            .map(GitStash::ref)
                                                            .orElse("the stash"),
                                            " Stash ",
                                            List.of("↑↓ line", "←→ file", "esc back"),
                                            false,
                                            "Asking git for the stash",
                                            width,
                                            height)
                                    : stashesDialog(stashes, width, height, now);
                        case RepoPopup.Remotes remotes -> remotesDialog(remotes, width, height);
                        case RepoPopup.Worktrees worktrees -> worktreesDialog(worktrees, state.agents(), width, height);
                        case RepoPopup.Stacks stacks -> stacksDialog(stacks, width, height, now);
                    });
            return withTextLinksList(popup, state, width, height);
        }
        if (state.screen() == Screen.PICKER && state.picker().context().open()) {
            return stack(screen, scopeDialog(state.picker(), height));
        }
        return withTextLinksList(screen, state, width, height);
    }

    /** {@code under} with the list J opened over its text, the README's included, while that text is on screen. */
    private Element withTextLinksList(Element under, AppState state, int width, int height) {
        return TextLinks.shown(state, width)
                .<Element>map(
                        list -> stack(under, textLinksDialog(list, state.open().repo(), width, height)))
                .orElse(under);
    }

    /**
     * The issues and pull requests a text links to, each once in reading order: state, reference and title, which GitHub
     * fills in as it answers. A row it does not know keeps its reference alone.
     */
    Element textLinksDialog(TextLinks list, RepoRef open, int width, int height) {
        int dialogWidth = Math.min(readerWidth(width), Math.max(confirmWidth(width), 72));
        int inner = dialogWidth - 4;
        List<String> references = list.rows().stream()
                .map(row -> row.reference() == null ? "" : row.label(open))
                .toList();
        int referenceWidth = references.stream().mapToInt(CharWidth::of).max().orElse(0);
        List<Line> rows = new ArrayList<>();
        for (int index = 0; index < list.rows().size(); index++) {
            TextLinks.Row row = list.rows().get(index);
            boolean selected = index == list.cursor();
            if (row.reference() == null) {
                rows.add(linkRow(row, open, selected, inner, RELATION_WIDTH));
                continue;
            }
            List<Span> spans = new ArrayList<>();
            spans.add(marker(selected));
            spans.add(row.item()
                    .map(item -> Span.styled(pickerIcon(item), linkedStyle(item)))
                    .orElseGet(() -> Span.styled(" · ", theme.label())));
            spans.add(Span.styled(pad(references.get(index), referenceWidth + 1), referenceStyle()));
            spans.add(Span.raw(" " + row.item().map(Linked::title).orElse("")));
            rows.add(selectable(spans, selected, inner));
        }
        List<Line> notes = new ArrayList<>();
        if (rows.isEmpty()) {
            notes.add(line(" No GitHub links or mentions here", theme.label()));
        } else if (list.requestId() != 0) {
            notes.add(padded(pending("Asking GitHub for the titles")));
        } else if (list.failure().isPresent()) {
            notes.add(padded(failure("Cannot read the titles: " + list.failure().get())));
        }
        int room = Math.max(1, height - 2 - 2 - 2 - notes.size());
        List<Element> elements = new ArrayList<>();
        if (!rows.isEmpty()) {
            for (var line : window(rows, list.cursor(), room)) elements.add(lineElement(line));
        }
        if (!notes.isEmpty()) {
            for (var note : notes) elements.add(lineElement(note));
        }
        elements.add(lineElement(Line.empty()));
        elements.add(lineElement(padded(
                rows.isEmpty()
                        ? Line.from(Span.styled(" esc ", theme.keyChip()), Span.styled(" close", theme.keyLabel()))
                        : Line.from(
                                Span.styled(" enter ", theme.keyChip()),
                                Span.styled(" open   ", theme.keyLabel()),
                                Span.styled(" o ", theme.keyChip()),
                                Span.styled(" browser   ", theme.keyLabel()),
                                Span.styled(" esc ", theme.keyChip()),
                                Span.styled(" close", theme.keyLabel())))));
        return popup(" Links in " + list.title() + " ", elements)
                .width(dialogWidth)
                .length(Math.min(rows.size(), room) + notes.size() + 2 + 2);
    }

    // Header

    /**
     * The band at the top: the app, then the tab strip Tab moves along. At home that is the five start pages, the inbox
     * with its unread count; in a repository, its name and its tabs.
     */
    private Element header(AppState state, int width) {
        List<Span> tabs = new ArrayList<>();
        String brand = " ◆ gh-luna   ";
        if (state.screen() == Screen.REPOSITORY) {
            RepoWork work = state.open().work();
            List<Section> shown = Section.shown(state.open().info());
            long running =
                    state.agents().within(Optional.of(state.open().repo())).running();
            tabs = repositoryTabs(work, shown, running, false, TabCounts.ALL);
            // The repository's name keeps some room: the tabs take their short labels first, then the brand gives up
            // its name, then the gaps between the tabs go, and last only the tab on screen keeps its count
            int wanted = Math.min(NAME_ROOM, CharWidth.of(state.open().repo().fullName()));
            if (nameRoom(width, brand, tabs) < wanted) {
                tabs = repositoryTabs(work, shown, running, true, TabCounts.ALL);
            }
            if (nameRoom(width, brand, tabs) < wanted) {
                brand = " ◆ ";
            }
            if (nameRoom(width, brand, tabs) < wanted) {
                tabs = closer(tabs);
            }
            if (nameRoom(width, brand, tabs) < Math.min(wanted, SHORT_NAME_ROOM)) {
                tabs = closer(repositoryTabs(work, shown, running, true, TabCounts.ACTIVE));
            }
            // On a very narrow terminal the last count goes, then the brand, then the space inside the tabs
            if (width < CharWidth.of(brand) + Line.from(tabs).width()) {
                tabs = closer(repositoryTabs(work, shown, running, true, TabCounts.NONE));
            }
            if (width < CharWidth.of(brand) + Line.from(tabs).width()) {
                brand = "";
            }
            if (width < Line.from(tabs).width()) {
                tabs = repositoryTabs(work, shown, running, true, TabCounts.TIGHT);
            }
        } else {
            tabs.add(tab("Dashboard", state.screen() == Screen.DASHBOARD));
            tabs.add(Span.styled(" ", theme.band()));
            tabs.add(tab("Search", state.screen() == Screen.SEARCH));
            tabs.add(Span.styled(" ", theme.band()));
            tabs.add(tab("Inbox" + inboxCount(state.inbox()), state.screen() == Screen.INBOX));
            tabs.add(Span.styled(" ", theme.band()));
            tabs.add(tab("Feed", state.screen() == Screen.FEED));
            tabs.add(Span.styled(" ", theme.band()));
            tabs.add(tab("Agents", state.screen() == Screen.AGENTS));
            tabs.add(Span.styled(" ", theme.band()));
            String repositories =
                    width < Line.from(tabs).width() + CharWidth.of(" ◆  Repositories ") ? "Repos" : "Repositories";
            tabs.add(tab(repositories, state.screen() == Screen.PICKER));
            // On a narrow terminal the brand gives up its name, so the last tab is not cut
            if (width < CharWidth.of(brand) + Line.from(tabs).width()) {
                brand = " ◆ ";
            }
        }
        String right = "v" + version + " ";
        int tabsWidth = Line.from(tabs).width();
        // The tabs are what Tab moves along, so they keep their room: the version goes first, then the name shrinks
        int name = state.screen() == Screen.REPOSITORY
                ? 3 + CharWidth.of(state.open().repo().fullName())
                : 0;
        boolean showVersion = width - CharWidth.of(brand) - tabsWidth - name >= right.length();
        List<Span> spans = new ArrayList<>();
        spans.add(Span.styled(brand, theme.brand()));
        if (state.screen() == Screen.REPOSITORY) {
            int room = width - CharWidth.of(brand) - tabsWidth - 3 - (showVersion ? right.length() : 0);
            String repository = state.open().repo().fullName();
            // The tabs are never cut: with too little room left, the name goes
            if (CharWidth.of(repository) <= room || room >= 4) {
                spans.add(Span.styled(
                        CharWidth.of(repository) > room ? fit(repository, room).strip() : repository,
                        theme.band().bold()));
                spans.add(Span.styled("   ", theme.band()));
            }
        }
        spans.addAll(tabs);
        Element left = cut(Text.from(Line.from(spans))).style(theme.band()).fill();
        return showVersion
                ? row(left, text(right).style(theme.band().fg(theme.muted())).length(right.length()))
                        .length(1)
                : row(left).length(1);
    }

    /** Room the repository's name keeps in the header before the tabs take their short labels. */
    private static final int NAME_ROOM = 24;

    /** What the name keeps once only the counts are left to give up: they matter more than the end of a long name. */
    private static final int SHORT_NAME_ROOM = 12;

    private static int nameRoom(int width, String brand, List<Span> tabs) {
        return width - CharWidth.of(brand) - Line.from(tabs).width() - 3;
    }

    /** {@code tabs} without the gaps between them: the space inside each still parts them. */
    private static List<Span> closer(List<Span> tabs) {
        return tabs.stream().filter(span -> !span.content().equals(" ")).toList();
    }

    /** Which tabs of a repository show their count. Agents that run always show theirs: they may need the user. */
    private enum TabCounts {
        ALL,
        ACTIVE,
        NONE,
        /** As {@link #NONE}, with no space around the labels. */
        TIGHT
    }

    private List<Span> repositoryTabs(
            RepoWork work, List<Section> shown, long running, boolean compact, TabCounts counts) {
        List<Span> tabs = new ArrayList<>();
        for (Section section : shown) {
            String label = compact ? section.shortLabel() : section.label();
            boolean active = section == work.section();
            boolean counted = counts == TabCounts.ALL
                    || (active && counts == TabCounts.ACTIVE)
                    || (section == Section.AGENTS && running > 0);
            String text = label + (counted ? tabCount(work, section, running) : "");
            tabs.add(counts == TabCounts.TIGHT ? tabSpan(text, active) : tab(text, active));
            tabs.add(Span.styled(" ", theme.band()));
        }
        return tabs;
    }

    private Span tab(String label, boolean active) {
        return tabSpan(" " + label + " ", active);
    }

    private Span tabSpan(String text, boolean active) {
        return Span.styled(text, active ? theme.activeTab() : theme.inactiveTab());
    }

    Line link(String url) {
        return line(url, Style.EMPTY.fg(theme.accent()).underlined());
    }

    private static String tabCount(RepoWork work, Section section, long running) {
        if (section == Section.AGENTS) {
            // As the inbox: none says nothing, and leaves its room to the others
            return running == 0 ? "" : " " + running;
        }
        if (section == Section.ACTIONS) {
            return work.actions().runs().map(runs -> " " + runCount(runs)).orElse("");
        }
        if (section == Section.RELEASES) {
            return work.releases().releases().isPresent() ? " " + releaseCount(work.releases()) : "";
        }
        if (section == Section.DISCUSSIONS) {
            return DiscussionView.count(work.discussions());
        }
        Pane pane = switch (section) {
            case OVERVIEW, ACTIONS, RELEASES, AGENTS, DISCUSSIONS -> null;
            case PULLS -> work.pulls();
            case ISSUES -> work.issues();
        };
        return pane == null ? "" : " " + count(pane.items());
    }

    /**
     * The unread threads after the inbox's name, once GitHub answered: none says nothing, a refusal says !, and a plus
     * says that GitHub has threads that are not counted.
     */
    private static String inboxCount(Inbox inbox) {
        if (inbox.threads().isEmpty()) {
            return inbox.failure().isPresent() ? " !" : "";
        }
        long unread = inbox.unread();
        return unread == 0 ? "" : " " + unread + (inbox.more() ? "+" : "");
    }

    /** The number of releases as the tab shows it: GitHub's count when it gave one, a plus when it has more. */
    private static String releaseCount(ReleasesTab tab) {
        ReleasesTab.Paging paging = tab.paging();
        if (paging.total().isPresent()) {
            return String.valueOf(paging.total().getAsInt());
        }
        return tab.allRows().size() + (paging.more() ? "+" : "");
    }

    /** The releases listed out of GitHub's count, when the tab holds fewer: how far back it reaches. */
    private static String listedReleases(ReleasesTab tab) {
        ReleasesTab.Paging paging = tab.paging();
        int listed = tab.allRows().size();
        return paging.total().isPresent() && listed < paging.total().getAsInt()
                ? listed + " of " + paging.total().getAsInt()
                : releaseCount(tab);
    }

    /** The number of runs as the tab shows it: 30+ when GitHub was asked for no more. */
    private static String runCount(List<WorkflowRun> runs) {
        return runs.size() + (runs.size() == ActionsClient.RUNS_LIMIT ? "+" : "");
    }

    /**
     * The size of a list as a tab or tile shows it: GitHub's count of the whole list when it gave one, else what the list
     * holds, with a plus when GitHub has more and … while loading.
     */
    private static String count(Items items) {
        return switch (items) {
            case Items.Ready ready
            when ready.total().isPresent() -> String.valueOf(ready.total().getAsInt());
            case Items.Ready ready -> ready.items().size() + (ready.more() ? "+" : "");
            case Items.Loading _ -> "…";
            case Items.NeedsSignIn _ -> "!";
            case Items.Failed _ -> "!";
        };
    }

    /**
     * The count after a list's title: how many it holds out of GitHub's count when it holds fewer, so a large list says
     * how far back it reaches.
     */
    private static String listedCount(Items items) {
        if (items instanceof Items.Ready ready
                && ready.total().isPresent()
                && ready.items().size() < ready.total().getAsInt()) {
            return ready.items().size() + " of " + ready.total().getAsInt();
        }
        return count(items);
    }

    /**
     * The row under the last item of a list GitHub has more of: the older items are on their way, or reaching the end
     * reads them, or GitHub lists none further back. Nothing for a list that holds every item.
     */
    private Optional<Line> olderLine(Pane pane, Items.Ready ready, String noun) {
        if (pane.searchShown()) {
            return foundLine(pane.found(), noun);
        }
        // A list read again whole says nothing here: it has no older items to wait for
        if (pane.growing().isPresent() || (ready.reading() && ready.more())) {
            return Optional.of(pending("Reading older " + noun));
        }
        if (!ready.more()) {
            return Optional.empty();
        }
        if (ready.canGrow()) {
            return Optional.of(line("↓ reads older " + noun, theme.label()));
        }
        return Optional.of(line("GitHub lists no older " + noun + " here: / narrows the newest", theme.label()));
    }

    /**
     * The row under the last item while what GitHub's search found shows: more of it on its way, or reaching the end
     * reads it, or the search lists no more. Nothing once every item found is read.
     */
    private Optional<Line> foundLine(Found found, String noun) {
        if (found.growing().isPresent()) {
            return Optional.of(pending("Reading more " + noun + " GitHub found"));
        }
        if (found.items().size() >= found.total()) {
            return Optional.empty();
        }
        if (found.canGrow()) {
            return Optional.of(line("↓ reads more " + noun + " GitHub found", theme.label()));
        }
        return Optional.of(line(
                "GitHub's search lists no more than " + WorkClient.FOUND * WorkClient.LAST_FOUND_PAGE
                        + ": narrow the keyword",
                theme.label()));
    }

    // Tiles

    /** A bordered tile. The focused one, which holds the selection, wears the accent. */
    Panel tile(String title, String note, boolean focused, Element content) {
        Line heading = Line.from(
                Span.styled(
                        " " + title, focused ? Style.EMPTY.fg(theme.accent()).bold() : Style.EMPTY.bold()),
                Span.styled(note.isEmpty() ? " " : " " + note + " ", theme.label()));
        return panel(content)
                .title(heading)
                .rounded()
                .borderColor(focused ? theme.accent() : theme.border())
                .padding(Padding.horizontal(1));
    }

    /** A tile sized to its lines. */
    Panel fitted(String title, String note, boolean focused, List<Line> lines) {
        return tile(title, note, focused, lines(lines)).length(lines.size() + TILE_ROWS);
    }

    // Picker

    private Column picker(PickerState picker, int bodyRows, int inner) {
        List<Line> context = new ArrayList<>(summary(picker));
        context.add(scopeLine(picker));
        context.add(folder(picker));
        Element contextTile = fitted("GitHub", "", false, context);

        List<Line> list = new ArrayList<>();
        if (picker.filtering() || !picker.filter().isEmpty()) {
            list.add(filterLine(picker, inner));
        }
        repoSearchLine(picker).ifPresent(list::add);
        List<PickerState.Row> rows = picker.rows();
        if (rows.isEmpty()) {
            list.addAll(emptyList(picker));
        } else {
            int room = Math.max(1, bodyRows - context.size() - 2 * TILE_ROWS - list.size());
            list.addAll(windowed(picker, rows, room, inner));
        }
        String note = picker.locals().isEmpty() && picker.remote().isEmpty()
                ? ""
                : entries(rows)
                        + (picker.sort() == RepoSort.NAME
                                ? ""
                                : " · by " + picker.sort().label())
                        + foundNote(picker)
                        + markedNote(picker);
        return column(contextTile, tile("Repositories", note, true, lines(list)).fill())
                .fill();
    }

    /**
     * The line under the filter of the repository list: GitHub's repository search under way, why it failed, that it
     * found more than it gives, or that Enter asks it.
     */
    private Optional<Line> repoSearchLine(PickerState picker) {
        PickerSearch search = picker.search();
        String keyword = picker.filter();
        if (search.answers(keyword)) {
            if (search.isSearching()) {
                return Optional.of(pending("Searching GitHub for repositories matching \"" + keyword + "\""));
            }
            if (search.failure().isPresent()) {
                return Optional.of(
                        warning("Cannot search GitHub: " + search.failure().get()));
            }
            FoundRepos found = search.found().orElseThrow();
            if (found.total() > found.repos().size()) {
                return Optional.of(line(
                        "GitHub gives its best " + found.repos().size() + " of " + found.total()
                                + ": narrow the keyword",
                        theme.label()));
            }
            return Optional.empty();
        }
        if (picker.wantsSearch()) {
            return Optional.of(line("Enter searches all of GitHub's repositories", theme.label()));
        }
        return Optional.empty();
    }

    /** How many repositories GitHub's search found for the filter, after the count of the list. */
    private static String foundNote(PickerState picker) {
        if (!picker.search().keptFor(picker.filter())) {
            return "";
        }
        return " · " + picker.search().found().orElseThrow().total() + " found on GitHub";
    }

    /** How many repositories are marked, and when no more can be. */
    private static String markedNote(PickerState picker) {
        int marked = picker.marked().size();
        if (marked == 0) {
            return "";
        }
        return " · " + marked + " marked" + (marked >= PickerState.MAX_MARKS ? " (the most)" : "");
    }

    private static long entries(List<PickerState.Row> rows) {
        return rows.stream().filter(PickerState.Row.Item.class::isInstance).count();
    }

    private List<Line> windowed(PickerState picker, List<PickerState.Row> rows, int room, int inner) {
        List<Line> lines = new ArrayList<>();
        // As clampedCursor, without building the rows again
        int cursor = Math.min(Math.max(picker.cursor(), 0), rows.size() - 1);
        int start = windowStart(rows.size(), cursor, room);
        for (int index = start; index < Math.min(rows.size(), start + room); index++) {
            boolean selected = index == cursor;
            Line row = switch (rows.get(index)) {
                case PickerState.Row.Header header -> groupHeader(header, selected, inner);
                case PickerState.Row.Item item ->
                    entryRow(
                            item.entry(),
                            selected,
                            picker.isMarked(item.entry().repo()),
                            picker.search()
                                    .starsFor(picker.filter(), item.entry().repo()),
                            inner);
            };
            lines.add(row);
        }
        return lines;
    }

    /** One or two lines saying what GitHub answered, and what to do about it. Each line fits in 80 columns. */
    private List<Line> summary(PickerState picker) {
        Optional<RepoListing> remote = picker.remote();
        if (remote.isEmpty()) {
            return List.of(pending("Asking GitHub for the repositories of this scope"));
        }
        return switch (remote.get()) {
            case RepoListing.Partial partial ->
                List.of(pending(partial.repos().size() + " repositories so far, still loading"));
            case RepoListing.Listed listed -> {
                Line signedIn = Line.from(
                        Span.styled("✓ ", Style.EMPTY.fg(theme.success()).bold()),
                        Span.raw("signed in as "),
                        Span.styled(
                                listed.login(), Style.EMPTY.fg(theme.accent()).bold()),
                        Span.styled(
                                " · " + listed.repos().size() + " repositories in this scope · token from "
                                        + listed.tokenSource(),
                                theme.label()));
                // A saved list GitHub could not confirm, or one it stopped giving partway, says so
                yield listed.notice()
                        .map(text -> List.of(signedIn, warning(text)))
                        .orElse(List.of(signedIn));
            }
            case RepoListing.NoToken _ ->
                List.of(
                        Line.from(
                                Span.styled(
                                        "! ", Style.EMPTY.fg(theme.warning()).bold()),
                                Span.raw("No GitHub token, showing local clones only.")),
                        line("  Run gh auth login, or set GH_TOKEN.", theme.label()));
            case RepoListing.Rejected rejected ->
                List.of(
                        Line.from(
                                Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()),
                                Span.raw("GitHub rejected the token from " + rejected.tokenSource() + ".")),
                        line("  Showing local clones only. Run gh auth refresh.", theme.label()));
            case RepoListing.Failed failed -> List.of(failure("Could not list repositories: " + failed.message()));
            case RepoListing.Owners _ -> List.of(Line.empty());
            case RepoListing.Skipped _ -> List.of(line("Local clones only: GitHub was not asked.", theme.label()));
        };
    }

    Line pending(String text) {
        return Line.from(Span.styled("⋯ ", theme.label()), Span.styled(text, theme.label()));
    }

    private Line scopeLine(PickerState picker) {
        return Line.from(
                Span.styled(pad("Scope", LABEL_WIDTH), theme.label()),
                Span.styled(RepoScope.label(picker.scope(), picker.login()), Style.EMPTY.bold()),
                Span.styled("   c to change", theme.label()));
    }

    private Line folder(PickerState picker) {
        return Line.from(
                Span.styled(pad("Folder", LABEL_WIDTH), theme.label()),
                Span.raw(picker.root().toString()),
                Span.styled(
                        " · depth " + CloneFinder.DEFAULT_DEPTH + " · "
                                + picker.locals().size() + (picker.locals().size() == 1 ? " clone" : " clones"),
                        theme.label()));
    }

    private Line filterLine(PickerState picker, int inner) {
        return filterLine(picker.filter(), picker.filtering(), PickerState.QUALIFIERS, inner);
    }

    Line filterLine(ListFilter filter, int inner) {
        return filterLine(filter.keyword(), filter.typing(), ListFilter.QUALIFIERS, inner);
    }

    private Line runFilterLine(ListFilter filter, int inner) {
        return filterLine(filter.keyword(), filter.typing(), ActionsTab.QUALIFIERS, inner);
    }

    /**
     * The keyword of a list, with a caret while it takes typed text. While typing, the qualifiers the list knows follow
     * it, narrowed to those the word being typed could become, so they can be found without the README.
     */
    Line filterLine(String keyword, boolean typing, List<String> qualifiers, int inner) {
        Style accent = Style.EMPTY.fg(theme.accent()).bold();
        List<Span> spans = new ArrayList<>(List.of(Span.styled("/ ", accent)));
        spans.addAll(typedSpans(keyword, typing, Style.EMPTY, inner - 3));
        if (typing) {
            List<String> suggestions = FilterQuery.suggestions(caret.throughWord(keyword), qualifiers);
            if (!suggestions.isEmpty()) {
                spans.add(Span.styled("  " + String.join(" ", suggestions), theme.label()));
            }
        }
        return Line.from(spans);
    }

    /** A text typed on one line: with {@code typing}, the caret in it, and its ends cut to keep the caret in view. */
    private List<Span> typedSpans(String text, boolean typing, Style style, int room) {
        if (!typing) {
            return List.of(Span.styled(text, style));
        }
        Caret.Shown shown = caret.shown(text, room);
        return List.of(
                Span.styled(shown.before(), style),
                Span.styled(Caret.MARK, Style.EMPTY.fg(theme.accent()).bold()),
                Span.styled(shown.after(), style));
    }

    /** The text of a popup's input, as {@link #typedSpans} draws it, in one span. */
    String typedText(String text, boolean typing, int room) {
        return typing ? caret.shown(text, room).toString() : text;
    }

    /**
     * The line under the keyword of a list that holds only the newest part of GitHub's: GitHub's search under way, why
     * it failed, how much of what it found shows, or that Enter asks it. Nothing for a list that holds every item.
     */
    private Optional<Line> searchLine(Pane pane, Items.Ready ready, String noun) {
        Found found = pane.found();
        String keyword = pane.filter().keyword();
        if (found.answers(keyword)) {
            if (found.isSearching()) {
                return Optional.of(pending("Searching GitHub for the " + noun + " matching \"" + keyword + "\""));
            }
            if (found.failure().isPresent()) {
                return Optional.of(
                        warning("Cannot search GitHub: " + found.failure().get()));
            }
            return Optional.empty();
        }
        if (pane.filter().typing() && ready.more() && RepoSearch.searchable(keyword)) {
            return Optional.of(line("Enter searches all of GitHub's " + noun, theme.label()));
        }
        return Optional.empty();
    }

    /** Whether GitHub's search answered for the keyword, and found nothing more than the list holds. */
    private static boolean searchedAll(Pane pane) {
        return pane.searchShown();
    }

    /** The count of what GitHub's search found for the keyword, after the count of the list. */
    private static String foundNote(Pane pane) {
        if (!pane.searchShown()) {
            return "";
        }
        Found found = pane.found();
        String read = found.items().size() < found.total() ? found.items().size() + " of " : "";
        return " · " + read + found.total() + " found on GitHub";
    }

    /** What a filtered list shows when nothing is left: why, and how to see the items again. */
    private Line noRows(ListFilter filter, int staleHidden, Items items) {
        if (!(items instanceof Items.Ready ready) || ready.items().isEmpty()) {
            return groupNote(items);
        }
        if (!filter.keyword().isEmpty()) {
            // A list GitHub has more of was only searched as far back as it reaches
            String reach = ready.more() ? " in the " + ready.items().size() + " newest" : "";
            return line("Nothing matches \"" + filter.keyword() + "\"" + reach + ".", theme.label());
        }
        if (staleHidden > 0) {
            return line("Nothing active in the last month. h shows " + staleHidden + " stale.", theme.label());
        }
        return groupNote(items);
    }

    /** The count a tile shows after its title, and how many stale items it leaves out. */
    private static String hiddenNote(int staleHidden) {
        return staleHidden > 0 ? " · " + staleHidden + " stale hidden" : "";
    }

    /** The order of a list, after its count; GitHub's own order goes unsaid. */
    private static String sortNote(ListFilter filter) {
        return filter.sort() == ListSort.UPDATED ? "" : " · by " + filter.sort().label();
    }

    private List<Line> emptyList(PickerState picker) {
        if (!picker.scanned() && picker.loadingRemote()) {
            return List.of(pending("Looking for clones and repositories"));
        }
        if (!picker.filter().isEmpty()) {
            String either = picker.search().shownFor(picker.filter()) ? " on GitHub either" : "";
            return List.of(line("No repository matches \"" + picker.filter() + "\"" + either + ".", theme.label()));
        }
        if (picker.loadingRemote()) {
            return List.of(pending("No local clones in this folder. Waiting for GitHub."));
        }
        return List.of(
                line("No repositories in this scope.", Style.EMPTY.bold()),
                line("Press c to choose another scope, or start gh-luna inside a clone.", theme.label()));
    }

    private Line groupHeader(PickerState.Row.Header header, boolean selected, int inner) {
        String marker = header.folded() ? "▸ " : "▾ ";
        return selectable(
                List.of(
                        marker(selected),
                        Span.styled(
                                marker + header.group() + " ",
                                Style.EMPTY.bold().fg(theme.accent())),
                        Span.styled("(" + header.count() + ")", theme.label())),
                selected,
                inner);
    }

    /**
     * A repository of the list: its name, then what GitHub says about it, private, a fork, archived or gone, each in its
     * colour. Where
     * it was found goes without saying: the group it sits under says it.
     */
    private Line entryRow(Entry entry, boolean selected, boolean marked, Optional<Integer> stars, int inner) {
        List<Span> flags = new ArrayList<>();
        stars.ifPresent(count -> flags.add(quiet("★ " + starCount(count))));
        if (entry.flags().privateRepo()) {
            if (!flags.isEmpty()) {
                flags.add(quiet(" · "));
            }
            flags.add(Span.styled("private", Style.EMPTY.fg(theme.restricted())));
        }
        if (entry.flags().fork()) {
            if (!flags.isEmpty()) {
                flags.add(quiet(" · "));
            }
            flags.add(Span.styled("fork", referenceStyle()));
        }
        if (entry.flags().archived()) {
            if (!flags.isEmpty()) {
                flags.add(quiet(" · "));
            }
            flags.add(Span.styled("archived", Style.EMPTY.fg(theme.warning())));
        }
        if (entry.flags().gone()) {
            if (!flags.isEmpty()) {
                flags.add(quiet(" · "));
            }
            flags.add(Span.styled("✗ not on GitHub", Style.EMPTY.fg(theme.error())));
        }
        int flagWidth =
                flags.stream().mapToInt(span -> CharWidth.of(span.content())).sum();
        int nameWidth = Math.max(20, Math.min(48, inner - 4 - flagWidth - 2));
        List<Span> spans = new ArrayList<>(List.of(
                marker(selected, marked),
                Span.styled(
                        entry.current() ? "● " : "○ ",
                        entry.current() ? Style.EMPTY.fg(theme.success()) : theme.label()),
                Span.styled(fit(entry.repo().fullName(), nameWidth) + " ", Style.EMPTY)));
        spans.addAll(flags);
        return selectable(spans, selected, inner);
    }

    /** A star count as GitHub shows it: {@code 950}, {@code 12.3k}, {@code 120k}. */
    static String starCount(int count) {
        if (count < 1000) {
            return Integer.toString(count);
        }
        if (count < 100_000) {
            return String.format(Locale.ROOT, "%.1fk", count / 1000.0).replace(".0k", "k");
        }
        return count / 1000 + "k";
    }

    // Repository

    /** {@code login} is the signed-in user, when known: the pull request screen offers assign or unassign by it. */
    private Column repository(AppState state, int bodyRows, int width, Instant now) {
        AppState.OpenRepo open = state.open();
        Optional<String> login = state.picker().login();
        AgentState agents = state.agents();
        RepoWork work = open.work();
        int inner = width - TILE_COLUMNS;
        if (work.pull().isPresent()) {
            return pullScreen(open, work.pull().get(), state.authorCount(), login, bodyRows, inner, now);
        }
        if (work.issue().isPresent()) {
            return issueScreen(open, work.issue().get(), state.authorCount(), login, bodyRows, inner, now);
        }
        return switch (work.section()) {
            case OVERVIEW -> overview(open, login, width, bodyRows);
            case PULLS ->
                itemList(
                        work.pulls(),
                        work.bulk(),
                        agents,
                        state.authorCount(),
                        bodyRows,
                        inner,
                        Section.PULLS,
                        now,
                        work.closedPulls());
            case ISSUES ->
                itemList(
                        work.issues(),
                        work.bulk(),
                        agents,
                        state.authorCount(),
                        bodyRows,
                        inner,
                        Section.ISSUES,
                        now,
                        work.closedIssues());
            case ACTIONS -> runList(work.actions(), bodyRows, inner, now);
            case RELEASES -> releaseList(work.releases(), bodyRows, inner, now);
            case AGENTS -> agentView.agentsScreen(state.agentRuns(), bodyRows, inner, now);
            case DISCUSSIONS ->
                work.discussion()
                        .map(screen -> discussionView.screen(
                                screen,
                                work.textSearch(),
                                TextSearch.conversationPlace(open.repo(), screen.number()),
                                open.textLinks(),
                                bodyRows,
                                inner,
                                now))
                        .orElseGet(() -> discussionView.list(work.discussions(), bodyRows, inner, now));
        };
    }

    /**
     * Two tiles of facts, the clone and GitHub, side by side when there is room, then the clone's files, or for a
     * repository that is not cloned the files of a branch on GitHub, and from {@link #WIDE} columns the README beside
     * them. The keys are on the status bar; what runs, what the last operation reported and why the branch cannot
     * update go underneath.
     */
    private Column overview(AppState.OpenRepo open, Optional<String> login, int width, int bodyRows) {
        RepoPlan plan = RepoPlan.of(open);
        List<Line> clone = List.of(
                open.path().isPresent()
                        ? field("Path", open.path().get().toString())
                        : field("Path", List.of(Span.styled("not cloned yet", theme.label()))),
                field("Branch", branchSpans(open)),
                field("Changes", changesSpans(open)));
        List<Line> github = new ArrayList<>();
        List<String> about = descriptionRows(open, width);
        for (int row = 0; row < about.size(); row++) {
            github.add(field(row == 0 ? "About" : "", about.get(row)));
        }
        github.addAll(List.of(
                field("Fork", forkSpans(open)),
                field("Default", List.of(Span.styled(defaultBranch(open), referenceStyle()))),
                field("Topics", topicSpans(open))));
        details(open).flatMap(RepoInfo.Details::stars).ifPresent(stars -> github.add(field("Stars", starSpans(stars))));
        details(open).flatMap(RepoInfo.Details::licence).ifPresent(licence -> github.add(field("Licence", licence)));
        details(open)
                .flatMap(RepoInfo.Details::homepage)
                .ifPresent(homepage -> github.add(field("Website", List.of(Span.styled(homepage, referenceStyle())))));
        Element facts;
        int factRows = factRows(open, width, bodyRows);
        int yearLines = yearLines(open, width, bodyRows);
        Panel cloneTile = fitted("Local clone", "", false, clone);
        if (width >= WIDE) {
            int left = width - githubWidth(width);
            int graphRows = factRows - CLONE_LINES - 2 * TILE_ROWS;
            facts = row(
                            yearLines > 0
                                    ? column(
                                                    cloneTile,
                                                    commitsTile(open, left - TILE_COLUMNS, graphRows, yearLines > 1))
                                            .fill()
                                    : cloneTile.fill(),
                            githubTile(open, github, List.of(), githubWidth(width))
                                    .length(githubWidth(width)))
                    .length(factRows);
        } else {
            int valueRoom = width - TILE_COLUMNS - LABEL_WIDTH;
            List<Element> last = new ArrayList<>();
            if (yearLines > 0) {
                last.add(commitsRow(open, valueRoom));
            }
            if (yearLines > 1) {
                last.add(lineElement(field("Top", committers(open, valueRoom))));
            }
            facts = column(cloneTile, githubTile(open, github, last, width)).length(factRows);
        }
        List<Line> activity = overviewActivity(open, plan);
        FileTree files = open.work().files();
        List<Element> parts = new ArrayList<>(List.of(facts));
        int room = Math.max(1, bodyRows - factRows - activity.size() - TILE_ROWS);
        if (open.path().isEmpty()) {
            parts.add(remoteFiles(open, width, room));
        } else if (files.isEmpty()) {
            parts.add(spacer());
        } else {
            boolean wide = width >= WIDE;
            int columns = wide ? fileColumns(width) : width;
            Panel tree = fileTile(
                    files,
                    open.git(),
                    columns - TILE_COLUMNS,
                    room,
                    String.valueOf(files.rows().size()),
                    !readmeFocused(open, width));
            String branch = open.git().map(GitStatus::branch).orElse("this branch");
            parts.add(
                    wide
                            ? row(
                                            tree.length(columns),
                                            readmeTile(
                                                            open.work().readme(),
                                                            Optional.empty(),
                                                            branch,
                                                            open.git(),
                                                            readmeWidth(width),
                                                            room,
                                                            readmeFocused(open, width),
                                                            open.work().link())
                                                    .fill())
                                    .fill()
                            : tree);
        }
        if (!activity.isEmpty()) {
            parts.add(activityLines(activity));
        }
        return column(parts.toArray(Element[]::new)).fill();
    }

    /**
     * The clone's files as a tree, drawn here rather than by TamboUI's tree so each part has its colour: the guides and
     * arrows stay quiet, folders stand out from files, and dotfiles step back. A changed file carries its letter, and a
     * folder that holds one a dot. The cursor's row is kept in view.
     */
    private Panel fileTile(FileTree files, Optional<GitStatus> git, int inner, int room, String note, boolean focused) {
        List<TreeRow> rows = new ArrayList<>();
        treeRows(files.root().children(), "", true, files, rows);
        int cursor = Clamp.index(files.cursor(), rows.size());
        IntFunction<Line> row = index -> selectable(treeSpans(rows.get(index), files, git), index == cursor, inner);
        List<Line> shown = windowed(List.of(), rows.size(), row, List.of(), cursor, room);
        return tile("Files", note, focused, lines(shown)).fill();
    }

    /** Whether R gave the keys to the README tile, on an overview wide enough to show it, with nothing proposed. */
    static boolean readmeFocused(AppState.OpenRepo open, int width) {
        return width >= WIDE
                && open.work().readme().focused()
                && open.proposed().isEmpty();
    }

    /** Columns the files take beside the README, on a wide overview: the README gets the rest. */
    private static int fileColumns(int width) {
        return Math.max(32, width * 2 / 5);
    }

    /** Columns of text in the README tile, on a wide overview. */
    static int readmeWidth(int width) {
        return Math.max(1, width - fileColumns(width) - TILE_COLUMNS);
    }

    /**
     * Rows of text in the README tile at {@code height}: the overview's body, less the facts, the lines of activity
     * under the files and the tile's borders. The model bounds scrolling with it.
     */
    static int readmeRows(AppState.OpenRepo open, int width, int height) {
        int bodyRows = height - CHROME_ROWS;
        return Math.max(
                1, bodyRows - factRows(open, width, bodyRows) - activityRows(open, RepoPlan.of(open)) - TILE_ROWS);
    }

    /** Rows of everything above the files: the fact tiles, with the commits of the year when they show. */
    private static int factRows(AppState.OpenRepo open, int width, int bodyRows) {
        return withYear(tileRows(open, width), width, yearLines(open, width, bodyRows));
    }

    /**
     * How much of the last year shows: 2 for its commits and who made them, 1 for the commits alone, 0 for neither.
     * They never push out a fact, nor leave the files without room.
     */
    private static int yearLines(AppState.OpenRepo open, int width, int bodyRows) {
        int rows = tileRows(open, width);
        for (int lines = 2; lines > 0; lines--) {
            int with = withYear(rows, width, lines);
            if (with == rows || bodyRows - with - TILE_ROWS >= MIN_FILE_ROWS) {
                return lines;
            }
        }
        return 0;
    }

    /** From WIDE a tile under the clone's, which GitHub's taller tile often leaves room for; below, a row for each. */
    private static int withYear(int rows, int width, int yearLines) {
        if (yearLines == 0 || width < WIDE) {
            return rows + yearLines;
        }
        return Math.max(rows, CLONE_LINES + GRAPH_ROWS + yearLines - 1 + 2 * TILE_ROWS);
    }

    /** Rows the overview's two fact tiles take at {@code width}: side by side from WIDE, one over the other below. */
    private static int tileRows(AppState.OpenRepo open, int width) {
        int github = GITHUB_LINES
                + descriptionRows(open, width).size()
                + (details(open).flatMap(RepoInfo.Details::stars).isPresent() ? 1 : 0)
                + (details(open).flatMap(RepoInfo.Details::licence).isPresent() ? 1 : 0)
                + (details(open).flatMap(RepoInfo.Details::homepage).isPresent() ? 1 : 0);
        int tiles = width >= WIDE ? Math.max(CLONE_LINES, github) + TILE_ROWS : CLONE_LINES + github + 2 * TILE_ROWS;
        return tiles;
    }

    /** Columns of GitHub's fact tile at {@code width}: the right half from WIDE, the whole width below. */
    private static int githubWidth(int width) {
        return width >= WIDE ? width / 2 : width;
    }

    /**
     * The commits of the last year under the clone's facts: the total in the title, the graph under it, then who made
     * them on the last row when {@code people}.
     */
    private Panel commitsTile(AppState.OpenRepo open, int inner, int rows, boolean people) {
        Optional<Activity> year = yearWithCommits(open);
        int graphRows = people ? rows - 1 : rows;
        Element graph = year.isPresent()
                ? row(bars(year.get(), inner, graphRows)).length(graphRows)
                : lines(List.of(Line.from(commitsStatus(open))), graphRows);
        return tile(
                        "Commits",
                        year.map(value -> yearTotal(open, value)).orElse(""),
                        false,
                        people
                                ? column(graph, lineElement(field("Top", committers(open, inner - LABEL_WIDTH))))
                                : graph)
                .fill();
    }

    /**
     * Those with the most commits in the last year, as many as fit in {@code room}, each with their number, then how many
     * others there are: {@code alice 528, bob 250, 19 more}.
     */
    private List<Span> committers(AppState.OpenRepo open, int room) {
        TopCommitters committers = open.work().committers();
        if (committers.figures().isPresent()) {
            TopCommitters.Figures figures = committers.figures().get();
            if (figures.top().isEmpty()) {
                return List.of(quiet("nobody in the last year"));
            }
            List<Span> spans = List.of();
            for (int named = figures.top().size(); named > 0; named--) {
                spans = named(figures, named);
                if (spans.stream()
                                .mapToInt(span -> CharWidth.of(span.content()))
                                .sum()
                        <= room) {
                    break;
                }
            }
            return spans;
        }
        if (committers.counting()) {
            return List.of(Span.styled("not ready yet", Style.EMPTY.fg(theme.warning())));
        }
        return withoutFigures(open, committers.failure());
    }

    private List<Span> named(TopCommitters.Figures figures, int count) {
        List<Span> spans = new ArrayList<>();
        for (Activity.Ranked ranked : figures.top().subList(0, count)) {
            if (!spans.isEmpty()) {
                spans.add(quiet(", "));
            }
            spans.add(Span.raw(ranked.person().name()));
            spans.add(quiet(" " + grouped(ranked.commits())));
        }
        int others = figures.everyone() - count;
        if (others > 0) {
            spans.add(quiet(", " + others + (figures.cut() ? "+" : "") + " more"));
        }
        return spans;
    }

    /** The same on one row of GitHub's tile: the total, then the graph in what is left, if that is enough for one. */
    private Element commitsRow(AppState.OpenRepo open, int room) {
        Optional<Activity> year = yearWithCommits(open);
        if (year.isEmpty()) {
            return lineElement(field("Commits", commitsStatus(open)));
        }
        String total = yearTotal(open, year.get()) + "  ";
        int left = room - CharWidth.of(total);
        Line text = field("Commits", total);
        if (left < MIN_BARS) {
            return lineElement(text);
        }
        return row(cut(Text.from(text)).length(LABEL_WIDTH + CharWidth.of(total)), bars(year.get(), left, 1))
                .length(1);
    }

    private static Optional<Activity> yearWithCommits(AppState.OpenRepo open) {
        return open.work()
                .commits()
                .read()
                .filter(ActivityClient.Read.Ready.class::isInstance)
                .map(read -> ((ActivityClient.Read.Ready) read).activity())
                .filter(year -> commitsOf(year) > 0);
    }

    private static int commitsOf(Activity year) {
        return year.weeks().stream().mapToInt(Activity.Week::commits).sum();
    }

    private static String yearTotal(AppState.OpenRepo open, Activity year) {
        return grouped(commitsOf(year)) + " in the last year" + onDefaultBranch(open);
    }

    /** GitHub counts the default branch only: said when the overview shows another one. */
    private static String onDefaultBranch(AppState.OpenRepo open) {
        String counted = defaultBranch(open);
        Optional<String> shown = open.path().isPresent()
                ? open.git().map(GitStatus::branch)
                : open.work().remote().branch();
        return counted.isEmpty()
                        || shown.filter(branch -> !branch.equals(counted)).isEmpty()
                ? ""
                : ", on " + counted;
    }

    /** What stands for the graph when there is none to draw. */
    private List<Span> commitsStatus(AppState.OpenRepo open) {
        YearCommits commits = open.work().commits();
        if (commits.read().isPresent()) {
            return switch (commits.read().get()) {
                case ActivityClient.Read.NotReady _ ->
                    List.of(
                            Span.styled("not ready yet", Style.EMPTY.fg(theme.warning())),
                            quiet(", GitHub is counting: r asks again"));
                case ActivityClient.Read.Ready _ -> List.of(quiet("none in the last year" + onDefaultBranch(open)));
            };
        }
        return withoutFigures(open, commits.failure());
    }

    /** What stands for figures GitHub has not given. */
    private List<Span> withoutFigures(AppState.OpenRepo open, Optional<String> failure) {
        // GitHub gave no facts either, and their row says why
        if (open.info().filter(info -> !(info instanceof RepoInfo.Details)).isPresent()) {
            return List.of(quiet("not available"));
        }
        return failure.map(message -> failure(message).spans()).orElseGet(() -> List.of(quiet("asking GitHub")));
    }

    /** One bar per week, or per few weeks when the year does not fit in {@code columns}. */
    private Element bars(Activity year, int columns, int rows) {
        return sparkline(barHeights(
                        year.weeks().stream().mapToInt(Activity.Week::commits).toArray(), columns, rows))
                .color(theme.accent())
                .fill();
    }

    /**
     * The commits of each bar, oldest first. The weeks are grouped from the last one back, so only the oldest bar can
     * hold fewer. A bar with commits gets at least the lowest mark, or a quiet week would read as an empty one.
     */
    static long[] barHeights(int[] weeks, int columns, int rows) {
        int each = weeksPerBar(weeks.length, columns);
        long[] bars = new long[Math.ceilDiv(weeks.length, each)];
        for (int index = 0; index < weeks.length; index++) {
            bars[bars.length - 1 - (weeks.length - 1 - index) / each] += weeks[index];
        }
        long lowest = Math.ceilDiv(Arrays.stream(bars).max().orElse(0), 8L * Math.max(1, rows));
        return Arrays.stream(bars)
                .map(bar -> bar == 0 ? 0 : Math.max(bar, lowest))
                .toArray();
    }

    private static int weeksPerBar(int weeks, int columns) {
        return Math.max(1, Math.ceilDiv(weeks, Math.max(1, columns)));
    }

    /**
     * The repository's description as GitHub shows it on its page, wrapped to the value column of GitHub's tile at
     * screen {@code width} and cut after {@link #DESCRIPTION_ROWS} rows. None when it has no description: the tile
     * gains no empty line.
     */
    static List<String> descriptionRows(AppState.OpenRepo open, int width) {
        Optional<String> description = details(open).flatMap(RepoInfo.Details::description);
        if (description.isEmpty()) {
            return List.of();
        }
        int room = Math.max(1, githubWidth(width) - TILE_COLUMNS - LABEL_WIDTH);
        List<String> rows = wrap(Line.from(Span.raw(description.get().replaceAll("\\s+", " "))), room).stream()
                .map(row -> row.spans().stream()
                        .map(Span::content)
                        .collect(Collectors.joining())
                        .stripTrailing())
                .toList();
        if (rows.size() <= DESCRIPTION_ROWS) {
            return rows;
        }
        List<String> cut = new ArrayList<>(rows.subList(0, DESCRIPTION_ROWS));
        cut.set(DESCRIPTION_ROWS - 1, fit(cut.getLast() + " " + rows.get(DESCRIPTION_ROWS), room - 1) + "…");
        return List.copyOf(cut);
    }

    private static Optional<RepoInfo.Details> details(AppState.OpenRepo open) {
        return open.info().filter(RepoInfo.Details.class::isInstance).map(RepoInfo.Details.class::cast);
    }

    /**
     * The stars on GitHub's tile, as its page counts them, and whether the user gave one, in words: {@code ★ 41.2k,
     * starred by you}.
     */
    private List<Span> starSpans(RepoInfo.Stars stars) {
        List<Span> spans = new ArrayList<>(List.of(Span.raw("★ " + starCount(stars.count()))));
        if (stars.starred()) {
            spans.add(Span.styled(", starred by you", theme.label()));
        }
        return spans;
    }

    /**
     * GitHub's fact tile, with how the user watches the repository at its top right, in words. On a tile too narrow for
     * both, the watch state follows the title.
     *
     * @param last the rows under the lines
     */
    private Panel githubTile(AppState.OpenRepo open, List<Line> lines, List<Element> last, int outer) {
        int rows = lines.size() + last.size();
        List<Element> parts = new ArrayList<>(List.of(lines(lines, lines.size())));
        parts.addAll(last);
        Element content = last.isEmpty() ? lines(lines) : column(parts.toArray(Element[]::new));
        if (details(open).isEmpty()) {
            return tile("GitHub", "", false, content).length(rows + TILE_ROWS);
        }
        RepoInfo.Watching watching = details(open).get().watching();
        String state = !watching.answered()
                ? "asking GitHub"
                : watching.state().map(Subscription::watchLabel).orElse("unknown");
        String title = " GitHub";
        // One border column stays before the corner, so a popup over the tile leaves the border whole
        int fill = outer - 3 - CharWidth.of(title + " ") - CharWidth.of(" watch " + state + " ");
        if (fill < 1) {
            return tile("GitHub", "watch " + state, false, content).length(rows + TILE_ROWS);
        }
        Line heading = Line.from(
                Span.styled(title, Style.EMPTY.bold()),
                Span.raw(" "),
                Span.styled("─".repeat(fill), Style.EMPTY.fg(theme.border())),
                Span.styled(" watch ", theme.label()),
                watching.state().isPresent()
                        ? Span.raw(state)
                        : Span.styled(state, watching.answered() ? Style.EMPTY.fg(theme.warning()) : theme.label()),
                Span.raw(" "),
                Span.styled("─", Style.EMPTY.fg(theme.border())));
        return panel(content)
                .title(heading)
                .rounded()
                .borderColor(theme.border())
                .padding(Padding.horizontal(1))
                .length(rows + TILE_ROWS);
    }

    /**
     * The files of the branch on GitHub, for a repository that is not cloned, with the branch after their count. From
     * {@link #WIDE} columns the README sits beside them, as GitHub's page shows it under them.
     */
    private Element remoteFiles(AppState.OpenRepo open, int width, int room) {
        RemoteFiles remote = open.work().remote();
        FileTree files = open.work().files();
        String branch = remote.branch().or(() -> RepoPlan.defaultBranch(open)).orElse("");
        boolean wide = width >= WIDE;
        int columns = wide ? fileColumns(width) : width;
        Panel tree;
        if (remote.failure().isPresent()) {
            tree = tile(
                    "Files",
                    branch,
                    false,
                    lines(List.of(failure(remote.failure().get()))));
        } else if (remote.commit().isEmpty()) {
            tree = tile("Files", branch, false, lines(List.of(pending("Reading the files from GitHub"))));
        } else if (files.isEmpty()) {
            tree = tile(
                    "Files", "0 · " + branch, false, lines(List.of(line("No files on this branch.", theme.label()))));
        } else {
            String note = files.rows().size() + " · " + branch + extentNote(remote.extent());
            tree = fileTile(files, Optional.empty(), columns - TILE_COLUMNS, room, note, !readmeFocused(open, width));
        }
        if (!wide) {
            return tree.fill();
        }
        Optional<String> unavailable = remote.failure().isPresent()
                ? Optional.of("No files to read.")
                : remote.commit().isEmpty() ? Optional.of("") : Optional.empty();
        return row(
                        tree.length(columns),
                        readmeTile(
                                        open.work().readme(),
                                        unavailable,
                                        branch,
                                        Optional.empty(),
                                        readmeWidth(width),
                                        room,
                                        readmeFocused(open, width),
                                        open.work().link())
                                .fill())
                .fill();
    }

    private static String extentNote(ContentClient.Extent extent) {
        return switch (extent) {
            case READING -> " · reading more";
            case WHOLE -> "";
            case CUT -> " · cut short by GitHub";
            case UNFINISHED -> " · incomplete, r retries";
        };
    }

    /**
     * The README from its first visible row, laid out from Markdown as a comment is, or as plain text. When
     * it does not fit, the last row says how much is left. R gives it the keys, which then scroll it, and Enter on it
     * reads it all. A clone's README with local changes carries the letter the tree shows.
     *
     * @param unavailable why there is nothing to read yet: the tree is still read (blank) or could not be
     */
    private Panel readmeTile(
            ReadmeTile tile,
            Optional<String> unavailable,
            String branch,
            Optional<GitStatus> git,
            int inner,
            int room,
            boolean focused,
            ChosenLink link) {
        List<Line> shown = new ArrayList<>();
        String title = "README";
        String note = "";
        if (unavailable.isPresent()) {
            shown.add(
                    unavailable.get().isEmpty()
                            ? pending("Reading the README")
                            : line(unavailable.get(), theme.label()));
        } else if (!tile.read()) {
            shown.add(pending("Reading the README"));
        } else if (tile.failure().isPresent()) {
            shown.add(failure(tile.failure().get()));
        } else if (tile.readme().isEmpty()) {
            shown.add(line("No README on " + branch + ".", theme.label()));
        } else {
            String path = tile.readme().get().path();
            title = path;
            note = git.flatMap(status -> status.change(path))
                    .map(change -> change.letter() + " " + change.name().toLowerCase(Locale.ROOT))
                    .orElse("");
            List<CommentText.Row> rows = tile.rows(inner);
            // The link ] chose shows only while the tile has the keys that act on it
            Optional<CommentText.Link> chosen =
                    focused ? new LinkedText(LinkedText.readmePlace(tile), rows).chosen(link) : Optional.empty();
            int start = Clamp.to(tile.scroll(), rows.size() - room);
            int end = Math.min(rows.size(), start + room);
            for (int index = start; index < end; index++) {
                shown.add(Line.from(markedSpans(rows.get(index), chosen, index)));
            }
            if (end < rows.size()) {
                int left = rows.size() - end + 1;
                shown.set(shown.size() - 1, line("… " + plural(String.valueOf(left), "more line"), theme.label()));
            }
        }
        return tile(title, note, focused, lines(shown));
    }

    /** A folder in the accent colour, bold; a dotfile or dot folder as secondary text; any other file as plain text. */
    private Style treeStyle(String label) {
        boolean hidden = label.startsWith(".");
        if (!label.endsWith("/")) {
            return hidden ? theme.label() : Style.EMPTY;
        }
        return hidden ? theme.label().bold() : Style.EMPTY.fg(theme.accent()).bold();
    }

    /** New files in green, changed ones in yellow, deleted and conflicted ones in red. */
    private Style changeStyle(FileChange change) {
        Color color = switch (change) {
            case ADDED, UNTRACKED -> theme.success();
            case MODIFIED, RENAMED -> theme.warning();
            case DELETED, CONFLICTED -> theme.error();
        };
        return Style.EMPTY.fg(color).bold();
    }

    /** A row of the file tree before it is drawn: the lines that lead to the node, and whether its folder is open. */
    private record TreeRow(FileTree.Node node, String guide, boolean open) {}

    /** The rows of {@link FileTree#rows()}, in the same order: a node, then its children when it is open. */
    private static void treeRows(
            List<FileTree.Node> nodes, String indent, boolean top, FileTree files, List<TreeRow> rows) {
        for (FileTree.Node node : nodes) {
            boolean last = node == nodes.getLast();
            boolean open = node.directory() && files.expanded().contains(node.path());
            rows.add(new TreeRow(node, top ? "" : indent + (last ? "└─" : "├─"), open));
            if (open) {
                treeRows(node.children(), top ? "" : indent + (last ? "  " : "│ "), false, files, rows);
            }
        }
    }

    private List<Span> treeSpans(TreeRow row, FileTree files, Optional<GitStatus> git) {
        FileTree.Node node = row.node();
        List<Span> spans = new ArrayList<>();
        if (!row.guide().isEmpty()) {
            spans.add(Span.styled(row.guide(), Style.EMPTY.fg(theme.border())));
        }
        if (node.directory()) {
            spans.add(
                    Span.styled(row.open() ? "▼ " : "▶ ", Style.EMPTY.fg(row.open() ? theme.accent() : theme.muted())));
            spans.add(Span.styled(node.name() + "/", treeStyle(node.name() + "/")));
            if (git.filter(status -> status.changedUnder(node.path())).isPresent()) {
                spans.add(Span.styled(" •", Style.EMPTY.fg(theme.warning())));
            }
            return spans;
        }
        Optional<FileChange> change = git.flatMap(status -> status.change(node.path()));
        if (files.marked().contains(node.path()) && change.isPresent()) {
            spans.add(Span.styled(MARK + " ", Style.EMPTY.fg(theme.accent()).bold()));
        }
        spans.add(Span.styled(node.name(), treeStyle(node.name())));
        change.ifPresent(value -> spans.add(Span.styled(" " + value.letter(), changeStyle(value))));
        return spans;
    }

    /**
     * The list of the tab, its selected item in full in a tile underneath. {@code closed} is whether the list holds closed
     * and merged items too, not only open ones.
     */
    private Column itemList(
            Pane pane,
            Dashboard.Bulk bulk,
            AgentState agents,
            Optional<AuthorCount> count,
            int bodyRows,
            int inner,
            Section section,
            Instant now,
            boolean closed) {
        String noun = section == Section.PULLS ? "pull requests" : "issues";
        List<Line> lines = new ArrayList<>();
        Optional<WorkItem> selected = Optional.empty();
        Optional<Line> status = bulkStatus(bulk);
        status.ifPresent(lines::add);
        Optional<String> notice = notice(pane.items());
        switch (pane.items()) {
            case Items.Ready ready
            when ready.items().isEmpty() ->
                lines.add(line((closed ? "No " : "No open ") + noun + " in this repository.", Style.EMPTY.bold()));
            case Items.Ready ready -> {
                ListFilter filter = pane.filter();
                if (filter.active()) {
                    lines.add(filterLine(filter, inner));
                }
                Optional<Line> searched = searchLine(pane, ready, noun);
                searched.ifPresent(lines::add);
                List<WorkItem> visible = pane.rows();
                Optional<Line> older = olderLine(pane, ready, noun);
                if (visible.isEmpty()) {
                    lines.add(
                            searchedAll(pane)
                                    ? line(
                                            "Nothing matches \"" + filter.keyword() + "\" on GitHub either.",
                                            theme.label())
                                    : noRows(filter, pane.staleHidden(), ready));
                    older.ifPresent(lines::add);
                } else {
                    // As clampedCursor, without filtering and sorting the items again
                    int cursor = Math.min(Math.max(pane.cursor(), 0), visible.size() - 1);
                    int room = Math.max(
                            1,
                            bodyRows
                                    - TILE_ROWS
                                    - DETAIL_ROWS
                                    - (notice.isPresent() ? 1 : 0)
                                    - (status.isPresent() ? 1 : 0)
                                    - (filter.active() ? 1 : 0)
                                    - (searched.isPresent() ? 1 : 0));
                    int start = windowStart(visible.size(), cursor, room);
                    // The row about older items takes the last row only once the window reaches the end
                    if (older.isPresent() && start + room >= visible.size() && room > 1) {
                        room--;
                        start = windowStart(visible.size(), cursor, room);
                    }
                    ListFacts facts = section == Section.PULLS ? ListFacts.of(visible) : ListFacts.ofIssues(visible);
                    for (int index = start; index < Math.min(visible.size(), start + room); index++) {
                        lines.add(listRow(
                                section,
                                visible.get(index),
                                index == cursor,
                                bulk.isMarked(visible.get(index)),
                                agentWorking(agents, visible.get(index)),
                                facts,
                                inner,
                                now));
                    }
                    selected = Optional.of(visible.get(cursor));
                    if (start + room >= visible.size() && room > 1) {
                        older.ifPresent(lines::add);
                    }
                }
            }
            case Items.Loading _ -> lines.add(pending("Asking GitHub for " + noun));
            case Items.NeedsSignIn _ -> {
                lines.add(line(
                        "! Sign in to see " + noun,
                        Style.EMPTY.fg(theme.warning()).bold()));
                lines.add(line("  Run gh auth login, or set GH_TOKEN, then press r.", theme.label()));
            }
            case Items.Failed failed -> lines.add(failure(failed.message()));
        }
        notice.ifPresent(text -> lines.add(0, warning(text)));
        String note = listedCount(pane.items())
                + foundNote(pane)
                + (closed ? " · with closed" : "")
                + hiddenNote(pane.staleHidden())
                + sortNote(pane.filter());
        Element list = tile(section.label(), note, true, lines(lines)).fill();
        return (selected.isPresent() ? column(list, detail(selected.get(), count, inner, now)) : column(list)).fill();
    }

    // Actions

    /** The latest workflow runs, the selected one in full in a tile underneath. */
    private Column runList(ActionsTab actions, int bodyRows, int inner, Instant now) {
        List<Line> lines = new ArrayList<>();
        Optional<WorkflowRun> selected = Optional.empty();
        String scope = actions.workflow().map(Workflow::name).orElse("every workflow");
        actions.notice()
                .ifPresent(text -> lines.add(
                        text.startsWith("Not started")
                                ? failure(text)
                                : line("✓ " + text, Style.EMPTY.fg(theme.success()))));
        actions.failure().ifPresent(message -> lines.add(failure("Cannot read the runs: " + message)));
        if (actions.filter().active()) {
            lines.add(runFilterLine(actions.filter(), inner));
        }
        if (actions.signIn()) {
            lines.add(line(
                    "! Sign in to see the workflow runs",
                    Style.EMPTY.fg(theme.warning()).bold()));
            lines.add(line("  Run gh auth login, or set GH_TOKEN, then press r.", theme.label()));
        } else if (actions.runs().isEmpty()) {
            if (actions.failure().isEmpty()) {
                lines.add(pending("Asking GitHub for the runs of " + scope));
            }
        } else if (actions.allRows().isEmpty()) {
            lines.add(line(
                    actions.workflow().isPresent()
                            ? "No runs of " + scope + " yet. Esc shows every workflow."
                            : "No workflow runs in this repository.",
                    Style.EMPTY.bold()));
        } else if (actions.rows().isEmpty()) {
            lines.add(line("Nothing matches \"" + actions.filter().keyword() + "\".", theme.label()));
        } else {
            List<WorkflowRun> rows = actions.rows();
            int cursor = actions.clampedCursor();
            List<Line> shown = new ArrayList<>();
            for (int index = 0; index < rows.size(); index++) {
                shown.add(runRow(rows.get(index), index == cursor, inner, now));
            }
            int room = Math.max(1, bodyRows - TILE_ROWS - DETAIL_ROWS - lines.size());
            lines.addAll(window(shown, cursor, room));
            selected = Optional.of(rows.get(cursor));
        }
        String count = actions.filter().keyword().isEmpty() || actions.runs().isEmpty()
                ? actions.runs().map(AppView::runCount).orElse("…")
                : actions.rows().size() + " of " + runCount(actions.allRows());
        String note = count
                + (actions.workflow().isPresent() ? " · " + scope : "")
                + (actions.sort() == RunSort.NEWEST
                        ? ""
                        : " · " + actions.sort().label().toLowerCase(Locale.ROOT))
                + (actions.loading() && actions.runs().isPresent() ? " ⋯" : "");
        Element list = tile("Workflow runs", note, true, lines(lines)).fill();
        return (selected.isPresent() ? column(list, runDetail(selected.get(), now)) : column(list)).fill();
    }

    /** A run: its outcome, workflow, title, branch and age. */
    private Line runRow(WorkflowRun run, boolean selected, int inner, Instant now) {
        int workflowWidth = Math.min(22, Math.max(10, inner / 5));
        int branchWidth = Math.min(20, Math.max(8, inner / 6));
        int titleWidth = Math.max(8, inner - 2 - 2 - workflowWidth - branchWidth - AGE_WIDTH - 1);
        List<Span> spans = List.of(
                marker(selected),
                Span.styled(checkSymbol(run.outcome()) + " ", checkStyle(run.outcome())),
                Span.styled(pad(fit(run.workflow(), workflowWidth - 1), workflowWidth), theme.label()),
                Span.raw(pad(fit(run.title(), titleWidth - 1), titleWidth)),
                Span.styled(pad(fit(run.branch(), branchWidth - 1), branchWidth), referenceStyle()),
                Span.styled(padLeft(age(run.startedAt(), now), AGE_WIDTH), theme.label()));
        return selectable(spans, selected, inner);
    }

    /** The selected run in full: the rows cut its title, and leave out its event, actor and length. */
    private Element runDetail(WorkflowRun run, Instant now) {
        List<String> facts = new ArrayList<>(List.of(run.event(), run.branch(), "by " + run.actor()));
        facts.add(ago(run.startedAt(), now));
        run.took().ifPresent(took -> facts.add("took " + took(took)));
        if (run.attempt() > 1) {
            facts.add("attempt " + run.attempt());
        }
        List<Line> lines = List.of(
                Line.from(
                        Span.styled(run.workflow() + " #" + run.number(), Style.EMPTY.bold()),
                        Span.raw("  " + run.title())),
                Line.from(
                        Span.styled(
                                checkSymbol(run.outcome()) + " " + run.state(),
                                checkStyle(run.outcome()).bold()),
                        Span.styled(
                                " · "
                                        + String.join(
                                                " · ",
                                                facts.stream()
                                                        .filter(fact -> !fact.isBlank() && !fact.equals("by "))
                                                        .toList()),
                                theme.label())),
                link(run.url()));
        return fitted("Selected", "", false, lines);
    }

    // Releases

    /** The latest releases, the selected one in full in a tile underneath. */
    private Column releaseList(ReleasesTab releases, int bodyRows, int inner, Instant now) {
        List<Line> lines = new ArrayList<>();
        Optional<Release> selected = Optional.empty();
        releases.notice().ifPresent(note -> lines.add(noteLine(note)));
        releases.failure().ifPresent(message -> lines.add(failure("Cannot read the releases: " + message)));
        if (releases.filter().active()) {
            lines.add(
                    filterLine(releases.filter().keyword(), releases.filter().typing(), ReleasesTab.QUALIFIERS, inner));
        }
        if (releases.signIn()) {
            lines.add(line(
                    "! Sign in to see the releases",
                    Style.EMPTY.fg(theme.warning()).bold()));
            lines.add(line("  Run gh auth login, or set GH_TOKEN, then press r.", theme.label()));
        } else if (releases.releases().isEmpty()) {
            if (releases.failure().isEmpty()) {
                lines.add(pending("Asking GitHub for the releases"));
            }
        } else if (releases.allRows().isEmpty()) {
            lines.add(line("No releases in this repository.", Style.EMPTY.bold()));
        } else if (releases.rows().isEmpty()) {
            // Releases GitHub has more of were only searched as far back as they reach
            String reach =
                    releases.paging().more() ? " in the " + releases.allRows().size() + " newest" : "";
            lines.add(line("Nothing matches \"" + releases.filter().keyword() + "\"" + reach + ".", theme.label()));
            olderReleases(releases).ifPresent(lines::add);
        } else {
            List<Release> rows = releases.rows();
            int cursor = releases.clampedCursor();
            int room = Math.max(1, bodyRows - TILE_ROWS - DETAIL_ROWS - lines.size());
            int start = windowStart(rows.size(), cursor, room);
            Optional<Line> older = olderReleases(releases);
            // The row about older releases takes the last row only once the window reaches the end
            if (older.isPresent() && start + room >= rows.size() && room > 1) {
                room--;
                start = windowStart(rows.size(), cursor, room);
            }
            // Only the rows that fit are drawn: a tab can hold thousands of releases
            for (int index = start; index < Math.min(rows.size(), start + room); index++) {
                lines.add(releaseRow(rows.get(index), index == cursor, inner, now));
            }
            if (start + room >= rows.size() && room > 1) {
                older.ifPresent(lines::add);
            }
            selected = Optional.of(rows.get(cursor));
        }
        String count = releases.releases().isEmpty()
                ? "…"
                : releases.filter().keyword().isEmpty()
                        ? listedReleases(releases)
                        : releases.rows().size() + " of " + releases.allRows().size();
        String note = count
                + (releases.sort() == ReleaseSort.NEWEST
                        ? ""
                        : " · " + releases.sort().label().toLowerCase(Locale.ROOT))
                + (releases.loading() && releases.releases().isPresent() ? " ⋯" : "");
        Element list = tile("Releases", note, true, lines(lines)).fill();
        return (selected.isPresent() ? column(list, releaseDetail(selected.get(), now)) : column(list)).fill();
    }

    /**
     * The row under the last release when GitHub has older ones: they are on their way, or reaching the end reads them,
     * or GitHub lists none further back. Nothing when the tab holds every release.
     */
    private Optional<Line> olderReleases(ReleasesTab tab) {
        ReleasesTab.Paging paging = tab.paging();
        if (paging.growing().isPresent() || (paging.reading() && paging.more())) {
            return Optional.of(pending("Reading older releases"));
        }
        if (!paging.more()) {
            return Optional.empty();
        }
        if (paging.canGrow()) {
            return Optional.of(line("↓ reads older releases", theme.label()));
        }
        return Optional.of(line("GitHub lists no older releases here: / narrows the newest", theme.label()));
    }

    /** A release: its kind, tag, name and age. */
    private Line releaseRow(Release release, boolean selected, int inner, Instant now) {
        int tagWidth = Math.min(20, Math.max(10, inner / 5));
        int kindWidth = 12;
        int titleWidth = Math.max(8, inner - 2 - 2 - tagWidth - kindWidth - AGE_WIDTH - 1);
        List<Span> spans = List.of(
                marker(selected),
                Span.styled(releaseSymbol(release) + " ", releaseStyle(release)),
                Span.styled(pad(fit(release.tag(), tagWidth - 1), tagWidth), referenceStyle()),
                // The tag is already in its column: a release without a name leaves its title empty
                Span.raw(pad(fit(release.name(), titleWidth - 1), titleWidth)),
                Span.styled(pad(release.kind(), kindWidth), releaseStyle(release)),
                Span.styled(padLeft(age(release.publishedAt(), now), AGE_WIDTH), theme.label()));
        return selectable(spans, selected, inner);
    }

    /** The selected release in full: the row cuts its title, and leaves out its author and files. */
    private Element releaseDetail(Release release, Instant now) {
        List<Line> lines = List.of(
                Line.from(
                        Span.styled(release.title(), Style.EMPTY.bold()),
                        Span.styled(
                                release.title().equals(release.tag()) ? "" : "  " + release.tag(), referenceStyle())),
                releaseFacts(release, now),
                link(release.url()));
        return fitted("Selected", "", false, lines);
    }

    /** Its kind, when it was published and by whom, and its files. */
    private Line releaseFacts(Release release, Instant now) {
        List<String> facts = new ArrayList<>();
        facts.add((release.draft() ? "created " : "published ") + ago(release.publishedAt(), now));
        if (!release.author().isBlank()) {
            facts.add("by " + release.author());
        }
        facts.add(plural(String.valueOf(release.assets().size()), "file"));
        if (!release.assets().isEmpty()) {
            facts.add(plural(thousands(release.downloadCount()), "download"));
        }
        List<Span> spans = new ArrayList<>();
        if (!release.kind().isEmpty()) {
            spans.add(Span.styled(
                    releaseSymbol(release) + " " + release.kind(),
                    releaseStyle(release).bold()));
            spans.add(Span.styled(" · ", theme.label()));
        }
        spans.add(Span.styled(String.join(" · ", facts), theme.label()));
        return Line.from(spans);
    }

    /** Every status carries a symbol: the latest release passes, a pre-release warns, a draft is not out yet. */
    private static String releaseSymbol(Release release) {
        if (release.draft()) {
            return "–";
        }
        if (release.prerelease()) {
            return "!";
        }
        return release.latest() ? "✓" : "·";
    }

    private Style releaseStyle(Release release) {
        if (release.draft()) {
            return theme.label();
        }
        if (release.prerelease()) {
            return Style.EMPTY.fg(theme.warning());
        }
        return release.latest() ? Style.EMPTY.fg(theme.success()) : theme.label();
    }

    /** Rows the diff popup shows: a failed refresh takes one of them for its reason, under the diff. */
    static int diffRows(int height, PullPopup.Diff diff) {
        boolean failureLine = diff.failure().isPresent() && diff.files().isPresent();
        return Math.max(1, readerRows(height) - (failureLine ? 1 : 0));
    }

    /** Rows of notes in the release popup: what its facts, its files and its key line leave. */
    static int releaseNotesRows(int height, Release release) {
        return Math.max(
                1,
                height - 2 - 2 - 4 - releaseFileRows(height, release.downloads().size()));
    }

    /** Rows the files take in the release popup: all of them, or a third of the popup and the cursor's in view. */
    private static int releaseFileRows(int height, int files) {
        return files == 0 ? 0 : Math.min(files, Math.max(2, (height - 8) / 3));
    }

    /**
     * A release: its facts, its notes, which the arrows scroll, then its files, which the arrows choose once Tab moved
     * them there, and the link of the chosen file, which O copies.
     */
    private Element releaseDialog(
            RepoPopup.ReleasePage page, CommentText.Links links, RepoWork work, int width, int height, Instant now) {
        Release release = page.release();
        int inner = readerWidth(width) - 4;
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(padded(releaseFacts(release, now))));
        List<CommentText.Row> rows = CommentText.layout(release.notes(), readerTextWidth(width), links);
        Optional<CommentText.Link> chosenLink =
                new LinkedText(LinkedText.releasePlace(release), rows).chosen(work.link());
        TextSearch search = work.textSearch();
        String place = LinkedText.releasePlace(release);
        Map<Integer, List<TextSearch.Piece>> found = TextSearch.marked(rows, search.marks(place, ""));
        int visible = releaseNotesRows(height, release);
        int start = Clamp.to(page.scroll(), rows.size() - visible);
        int end = Math.min(rows.size(), start + visible);
        List<Line> notes = new ArrayList<>();
        if (rows.isEmpty()) {
            notes.add(line(" No release notes.", theme.label()));
        }
        for (int index = start; index < end; index++) {
            notes.add(indented(found(markedSpans(rows.get(index), chosenLink, index), found.get(index))));
        }
        elements.add(lines(notes, visible));
        List<Release.Asset> files = release.downloads();
        String position = rows.size() > visible ? "notes %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
        elements.add(lineElement(Line.from(
                Span.raw(" "),
                Span.styled(
                        files.isEmpty() ? "No files" : "Files",
                        page.onFiles() ? Style.EMPTY.fg(theme.accent()).bold() : Style.EMPTY.bold()),
                Span.styled(
                        (files.isEmpty() ? "" : " " + release.assets().size() + " + source code")
                                + (position.isEmpty() ? "" : " · " + position),
                        theme.label()))));
        List<Line> fileLines = new ArrayList<>();
        int cursor = Math.min(page.cursor(), Math.max(0, files.size() - 1));
        int sizeWidth = 10;
        int countWidth = 9;
        int nameWidth = Math.max(8, inner - 2 - sizeWidth - countWidth - 1);
        for (int index = 0; index < files.size(); index++) {
            Release.Asset file = files.get(index);
            boolean chosen = index == cursor;
            fileLines.add(selectable(
                    List.of(
                            Span.styled(
                                    chosen ? "› " : "  ",
                                    Style.EMPTY.fg(theme.accent()).bold()),
                            Span.styled(
                                    pad(fit(file.name(), nameWidth - 1), nameWidth),
                                    file.source() ? theme.label() : Style.EMPTY),
                            Span.styled(padLeft(file.source() ? "" : size(file.size()), sizeWidth), theme.label()),
                            Span.styled(
                                    padLeft(file.source() ? "" : "↓ " + thousands(file.downloads()), countWidth),
                                    theme.label())),
                    chosen && page.onFiles(),
                    inner));
        }
        if (!fileLines.isEmpty()) {
            int fileRows = releaseFileRows(height, files.size());
            elements.add(lines(window(fileLines, cursor, fileRows), fileRows));
        }
        elements.add(lineElement(
                page.selected().map(file -> padded(link(file.url()))).orElse(Line.empty())));
        String keys = files.isEmpty()
                ? " ↑↓ scroll · o browser · esc close"
                : page.onFiles()
                        ? " ↑↓ file · O copy link · tab notes · o browser · esc close"
                        : " ↑↓ scroll · O copy link · tab files · o browser · esc close";
        elements.add(lineElement(searchLine(search, place, rows, inner)
                .orElseGet(() -> page.note()
                        .map(note -> padded(noteLine(note)))
                        .orElseGet(() -> line(withFind(keys, inner), theme.label())))));
        String title = release.title().equals(release.tag()) ? release.tag() : release.tag() + " · " + release.title();
        return popup(" " + fit(title, Math.max(8, inner - 4)).strip() + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** A file's size as people read it: 900 B, 12 KB, 3.4 MB. */
    static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = -1;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return (value < 10 ? String.format(Locale.ROOT, "%.1f", value) : String.valueOf(Math.round(value))) + " "
                + units[unit];
    }

    /** A count with its thousands apart: 1,204. */
    static String thousands(long count) {
        return String.format(Locale.ROOT, "%,d", count);
    }

    /** A length as people read it: 45s, 3m 12s, 1h 5m. */
    static String took(Duration duration) {
        long seconds = duration.toSeconds();
        if (seconds < 60) {
            return seconds + "s";
        }
        if (seconds < 3600) {
            return seconds / 60 + "m " + seconds % 60 + "s";
        }
        return seconds / 3600 + "h " + seconds % 3600 / 60 + "m";
    }

    /**
     * The workflow picker: every workflow first, then each one with its file, and why a disabled one does not run. A
     * filter line shows while it is typed or set, and the workflows it keeps are the only ones listed under it.
     */
    private Element workflowsDialog(RepoPopup.Workflows popup, AppState.OpenRepo open, int width, int height) {
        int dialogWidth = readerWidth(width);
        int inner = dialogWidth - 4;
        List<Line> rows = new ArrayList<>();
        boolean filtered = popup.typing() || !popup.filter().isEmpty();
        if (popup.workflows().isEmpty()) {
            rows.add(popup.failure()
                    .map(message -> failure("Cannot read the workflows: " + message))
                    .orElseGet(() -> pending("Asking GitHub for the workflows")));
        } else {
            List<Workflow> workflows = popup.shown();
            Optional<Long> current = open.work().actions().workflow().map(Workflow::id);
            rows.add(selectable(
                    List.of(
                            marker(popup.cursor() == 0),
                            Span.styled(current.isEmpty() ? "● " : "  ", Style.EMPTY.fg(theme.accent())),
                            Span.styled("Every workflow", Style.EMPTY.bold())),
                    popup.cursor() == 0,
                    inner));
            int nameWidth = Math.min(40, Math.max(12, inner / 2));
            for (int index = 0; index < workflows.size(); index++) {
                Workflow workflow = workflows.get(index);
                boolean selected = popup.cursor() == index + 1;
                String state = workflow.active() ? "" : "  " + workflow.state().replace('_', ' ');
                rows.add(selectable(
                        List.of(
                                marker(selected),
                                Span.styled(
                                        current.filter(id -> id == workflow.id())
                                                        .isPresent()
                                                ? "● "
                                                : "  ",
                                        Style.EMPTY.fg(theme.accent())),
                                Span.raw(pad(fit(workflow.name(), nameWidth - 1), nameWidth)),
                                Span.styled(workflow.file(), theme.label()),
                                Span.styled(state, Style.EMPTY.fg(theme.warning()))),
                        selected,
                        inner));
            }
            if (popup.workflows().get().isEmpty()) {
                rows.add(line("  This repository has no workflows.", theme.label()));
            } else if (workflows.isEmpty()) {
                rows.add(line("  No workflow matches \"" + popup.filter() + "\".", theme.label()));
            }
        }
        int room = Math.max(1, height - 2 - 2 - 2 - (filtered ? 1 : 0));
        List<Line> shown = window(rows, popup.cursor(), room);
        List<Element> elements = new ArrayList<>();
        if (filtered) {
            elements.add(lineElement(Line.from(
                    Span.styled("  workflow  ", theme.label()),
                    Span.styled(
                            typedText(popup.filter(), popup.typing(), inner - 13),
                            Style.EMPTY.fg(theme.accent()).bold()))));
        }
        shown.forEach(row -> elements.add(lineElement(row)));
        elements.add(lineElement(Line.empty()));
        elements.add(lineElement(line(
                popup.typing()
                        ? " enter shows its runs · esc clears the filter"
                        : " enter shows its runs · t runs it · / filter · o browser · esc close",
                theme.label())));
        return popup(" Workflows ", elements).width(dialogWidth).length(Math.min(height - 2, elements.size() + 2));
    }

    /**
     * The approval of a held run while its pull request is read, approved or refused. Once read, the confirmation over
     * it asks the question with its warning.
     */
    private Element approveRunDialog(RepoPopup.ApproveRun approve, int width) {
        int dialogWidth = confirmWidth(width);
        List<Element> rows = new ArrayList<>();
        WorkflowRun run = approve.run();
        rows.add(lineElement(padded(Line.from(
                Span.styled(run.workflow() + " #" + run.number(), Style.EMPTY.bold()),
                Span.styled(" · " + run.branch(), theme.label())))));
        Line status = approve.failure()
                .map(this::failure)
                .orElseGet(() -> approve.running().isPresent()
                        ? pending("Approving the run")
                        : approve.approval().isPresent()
                                ? warning(heldCount(approve.approval().get()))
                                : pending("Reading the pull request of this run"));
        wrap(status, dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row))));
        return popup(" Approve run ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /**
     * The re-run of a run: what can run again, the job under the cursor, the failed jobs or every job. The confirmation
     * over it asks the question, then it says how GitHub answered.
     */
    private Element rerunDialog(RepoPopup.Rerun rerun, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        WorkflowRun run = rerun.back().run();
        rows.add(lineElement(padded(Line.from(
                Span.styled(run.workflow() + " #" + run.number(), Style.EMPTY.bold()),
                Span.styled(" · " + run.title(), theme.label())))));
        List<RepoPopup.Rerun.Scope> choices = rerun.choices();
        if (choices.isEmpty() && rerun.failure().isEmpty()) {
            rows.add(lineElement(padded(rerun.back()
                    .failure()
                    .map(this::failure)
                    .orElseGet(() -> pending("Reading the jobs of this run")))));
        }
        for (RepoPopup.Rerun.Scope choice : choices) {
            boolean selected = rerun.chosen().filter(choice::equals).isPresent();
            rows.add(lineElement(selectable(
                    List.of(
                            marker(selected),
                            Span.raw(String.format(Locale.ROOT, "%-13s", rerunLabel(choice))),
                            Span.styled(rerunDetail(rerun, choice), theme.label())),
                    selected,
                    inner)));
        }
        Line status = rerun.failure()
                .map(this::failure)
                .orElseGet(() -> rerun.running().isPresent()
                        ? pending("Asking GitHub to run it again")
                        : line("It runs again on the same commit, as a new attempt of the run.", theme.label()));
        rows.add(lineElement(Line.empty()));
        wrap(status, dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row))));
        return popup(" Re-run ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /** The second line of the re-run's confirmation: which jobs run, and in which attempt. */
    private static String rerunConsequence(RepoPopup.Rerun rerun, RepoPopup.Rerun.Scope scope) {
        String attempt = "Attempt " + (rerun.back().run().attempt() + 1);
        return switch (scope) {
            case JOB -> attempt + " runs it and the jobs that need it.";
            case FAILED ->
                attempt + " runs "
                        + String.join(
                                ", ",
                                rerun.failedJobs().stream().map(RunJob::name).toList())
                        + (rerun.failedJobs().size() == 1
                                ? " and the jobs that need it."
                                : " and the jobs that need them.");
            case ALL -> attempt + " runs " + rerunDetail(rerun, scope) + ", those that passed too.";
        };
    }

    private static String rerunLabel(RepoPopup.Rerun.Scope choice) {
        return switch (choice) {
            case JOB -> "This job";
            case FAILED -> "Failed jobs";
            case ALL -> "All jobs";
        };
    }

    /** What a choice of the re-run takes: the job's name, the failed jobs' names, or how many jobs. */
    private static String rerunDetail(RepoPopup.Rerun rerun, RepoPopup.Rerun.Scope choice) {
        return switch (choice) {
            case JOB -> rerun.job().map(RunJob::name).orElse("");
            case FAILED ->
                rerun.failedJobs().size() + ": "
                        + String.join(
                                ", ",
                                rerun.failedJobs().stream().map(RunJob::name).toList());
            case ALL -> {
                int count = rerun.back().jobs().map(List::size).orElse(0);
                yield count == 1 ? "1 job" : count + " jobs";
            }
        };
    }

    /** The key that cancels the run, in a run popup's key line, while GitHub can still cancel it. */
    private static String cancelKey(WorkflowRun run) {
        return run.cancellable() ? " · x cancel" : "";
    }

    /** The cancel of a run: the confirmation over it asks the question, then it says how GitHub answered. */
    private Element cancelRunDialog(RepoPopup.CancelRun cancel, int width) {
        int dialogWidth = confirmWidth(width);
        List<Element> rows = new ArrayList<>();
        WorkflowRun run = cancel.run();
        rows.add(lineElement(padded(Line.from(
                Span.styled(run.workflow() + " #" + run.number(), Style.EMPTY.bold()),
                Span.styled(" · " + run.branch() + " · " + run.state(), theme.label())))));
        Line status = cancel.failure()
                .map(this::failure)
                .orElseGet(() -> cancel.running().isPresent()
                        ? pending("Asking GitHub to cancel the run")
                        : line("GitHub stops its jobs where they are, and the run ends as cancelled.", theme.label()));
        wrap(status, dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row))));
        return popup(" Cancel run ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /**
     * The watch popup: GitHub's three states, the current one marked with ●, each with what it notifies of. GitHub's
     * custom watch is only on its page, which o opens.
     */
    private Element watchDialog(RepoPopup.Watch watch, RepoRef repo, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        if (!watch.read() && watch.note().isEmpty()) {
            rows.add(lineElement(padded(pending("Asking GitHub how you watch " + repo.fullName()))));
        } else if (watch.read()) {
            for (int index = 0; index < RepoPopup.Watch.CHOICES.size(); index++) {
                Subscription choice = RepoPopup.Watch.CHOICES.get(index);
                boolean selected = index == watch.cursor();
                boolean current = watch.current().filter(choice::equals).isPresent();
                rows.add(lineElement(selectable(
                        List.of(
                                marker(selected),
                                Span.styled(current ? "● " : "  ", Style.EMPTY.fg(theme.accent())),
                                Span.styled(choice.watchLabel(), current ? Style.EMPTY.bold() : Style.EMPTY),
                                Span.styled("  " + choice.watchHelp(), theme.label())),
                        selected,
                        inner)));
            }
            rows.add(lineElement(Line.empty()));
            wrap(
                            line(
                                    "Custom, such as releases only: o opens GitHub, where only its own menu sets it.",
                                    theme.label()),
                            dialogWidth - 5)
                    .forEach(row -> rows.add(lineElement(padded(row))));
        }
        if (watch.running().isPresent()) {
            rows.add(lineElement(padded(pending("Asking GitHub to change it"))));
        }
        watch.note()
                .ifPresent(note ->
                        wrap(noteLine(note), dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row)))));
        return popup(" Watch " + repo.fullName() + " ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /** The hints of the stash, remotes and worktrees popups: their own while they browse, or the typing's. */
    private static List<KeyMap.Hint> listHints(RepoPopup.ListState<?> list, String tab, List<KeyMap.Hint> browsing) {
        if (list.proposed().isPresent()) {
            return KeyMap.CONFIRM_HINTS;
        }
        if (list.running().isPresent()) {
            return List.of(new KeyMap.Hint("q", "quit"));
        }
        if (list.input().isPresent()) {
            return KeyMap.inputHints(tab);
        }
        return browsing;
    }

    /** The U choice on a branch other than the default one: two rows, the switch first. */
    private Element defaultBranchDialog(RepoPopup.DefaultBranch choice, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        for (int index = 0; index < choice.choices().size(); index++) {
            boolean selected = index == choice.cursor();
            RepoPlan.Offer offer = choice.choices().get(index);
            List<Line> wrapped = wrap(Line.from(Span.raw(offer.text())), inner - 2);
            for (int line = 0; line < wrapped.size(); line++) {
                List<Span> spans = new ArrayList<>();
                spans.add(line == 0 ? marker(selected) : Span.raw("  "));
                spans.addAll(wrapped.get(line).spans());
                rows.add(lineElement(selectable(spans, selected, inner)));
            }
        }
        return popup(" Default branch ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /** The remotes a push may go to: each with its address and whether it is blocked. */
    private Element pushTargetDialog(RepoPopup.PushTarget target, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 72);
        List<Element> rows = new ArrayList<>();
        int longest = target.remotes().stream()
                .mapToInt(remote -> CharWidth.of(remote.name()))
                .max()
                .orElse(4);
        int nameWidth = Math.min(longest + 1, Math.max(4, inner / 3));
        for (int index = 0; index < target.remotes().size(); index++) {
            GitHubRemotes.Remote remote = target.remotes().get(index);
            boolean selected = index == target.cursor();
            boolean blocked = target.blocked().contains(remote.name());
            List<Span> spans = new ArrayList<>(List.of(
                    marker(selected), Span.styled(fit(remote.name(), nameWidth), Style.EMPTY.fg(theme.reference()))));
            if (blocked) {
                spans.add(Span.styled(" ✗ blocked", Style.EMPTY.fg(theme.error())));
            }
            spans.add(Span.styled(
                    " " + fit(GitSetting.masked(remote.url()), Math.max(4, inner - nameWidth - (blocked ? 13 : 3))),
                    theme.label()));
            rows.add(lineElement(selectable(spans, selected, inner)));
        }
        target.note().ifPresent(note -> wrap(noteLine(note), inner).forEach(row -> rows.add(lineElement(padded(row)))));
        String title =
                target.tag().map(tag -> " Push the tag " + tag.name() + " to ").orElse(" Push to ");
        return popup(title, rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /** The line being typed in a popup: each field after its label, the one typed into with the cursor. */
    private List<Element> inputRows(RepoPopup.LineInput input, int inner) {
        List<Element> rows = new ArrayList<>();
        int labelWidth = input.labels().stream().mapToInt(String::length).max().orElse(0) + 2;
        for (int index = 0; index < input.values().size(); index++) {
            boolean here = index == input.field();
            String value = input.values().get(index);
            int room = Math.max(4, inner - labelWidth - 3);
            // The end of a long value is where the cursor is, so it is the part shown
            String shown = here
                    ? typedText(value, true, room)
                    : CharWidth.of(value) > room ? "…" + end(value, room - 1) : value;
            rows.add(lineElement(Line.from(
                    Span.styled(" " + fit(input.labels().get(index), labelWidth), theme.label()),
                    Span.styled(shown, here ? Style.EMPTY.fg(theme.accent()).bold() : Style.EMPTY))));
        }
        return rows;
    }

    private void listFooter(RepoPopup.ListState<?> list, String running, List<Element> rows, int inner) {
        if (list.running().isPresent()) {
            rows.add(lineElement(pending(running)));
        }
        list.note().ifPresent(note -> wrap(noteLine(note), inner).forEach(row -> rows.add(lineElement(padded(row)))));
    }

    /** A popup with the border of those that ask for no caution. */
    DialogElement popup(String title, List<Element> rows) {
        return dialog(title, rows.toArray(Element[]::new)).rounded().borderColor(theme.accent());
    }

    private Element listDialog(String title, List<Element> rows, int inner, int width, int height) {
        return popup(title, rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /** The stashes, the newest first, under the row that stashes the changes. */
    private Element stashesDialog(RepoPopup.Stashes stashes, int width, int height, Instant now) {
        int inner = Math.min(readerTextWidth(width), 72);
        RepoPopup.ListState<GitStash> list = stashes.list();
        List<Element> rows = new ArrayList<>();
        list.failure().ifPresent(message -> rows.add(lineElement(failure("Cannot list the stashes: " + message))));
        if (list.items().isEmpty() && list.failure().isEmpty()) {
            rows.add(lineElement(pending("Asking git for the stashes")));
        } else if (list.items().isPresent()) {
            List<Line> lines = new ArrayList<>();
            int cursor = stashes.cursor();
            if (stashes.offersStash()) {
                lines.add(selectable(
                        List.of(
                                marker(cursor == 0),
                                Span.styled("+ stash ", Style.EMPTY.fg(theme.success())),
                                Span.raw(plural(String.valueOf(stashes.changes()), "changed file"))),
                        cursor == 0,
                        inner));
            }
            int offset = stashes.offersStash() ? 1 : 0;
            for (int index = 0; index < list.list().size(); index++) {
                GitStash stash = list.list().get(index);
                boolean selected = cursor == index + offset;
                String branch = stash.branch().map(name -> " " + name).orElse("");
                String age = stash.date().map(date -> " " + age(date, now)).orElse("");
                int room = Math.max(4, inner - CharWidth.of(stash.ref()) - CharWidth.of(branch) - age.length() - 4);
                lines.add(selectable(
                        List.of(
                                marker(selected),
                                Span.styled(stash.ref(), Style.EMPTY.fg(theme.reference())),
                                Span.styled(branch, Style.EMPTY.fg(theme.accent())),
                                Span.raw(" " + fit(stash.message(), room)),
                                Span.styled(age, theme.label())),
                        selected,
                        inner));
            }
            if (lines.isEmpty()) {
                lines.add(line(" No stash, and no change to stash.", theme.label()));
            }
            window(lines, cursor, Math.max(1, readerRows(height) - 5)).forEach(row -> rows.add(lineElement(row)));
        }
        list.typed().ifPresent(input -> {
            rows.add(lineElement(Line.empty()));
            rows.addAll(inputRows(input, inner));
            rows.add(lineElement(
                    line(" " + (stashes.untracked() ? "☑" : "☐") + " untracked files too (tab)", theme.label())));
        });
        listFooter(list, "Asking git to change the stashes", rows, inner);
        return listDialog(" Stashes ", rows, inner, width, height);
    }

    /** The remotes, each with its addresses, then the remotes worth adding. */
    private Element remotesDialog(RepoPopup.Remotes remotes, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 80);
        RepoPopup.ListState<GitRemote> list = remotes.list();
        List<Element> rows = new ArrayList<>();
        list.failure().ifPresent(message -> rows.add(lineElement(failure("Cannot list the remotes: " + message))));
        if (list.items().isEmpty() && list.failure().isEmpty()) {
            rows.add(lineElement(pending("Asking git for the remotes")));
        } else if (list.items().isPresent()) {
            List<Line> lines = new ArrayList<>();
            int cursor = remotes.cursor();
            int longest = list.list().stream()
                    .mapToInt(remote -> CharWidth.of(remote.name()))
                    .max()
                    .orElse(4);
            int nameWidth = Math.min(longest + 1, Math.max(6, inner / 4));
            for (int index = 0; index < list.list().size(); index++) {
                GitRemote remote = list.list().get(index);
                boolean selected = index == cursor;
                List<Span> spans = new ArrayList<>(List.of(
                        marker(selected),
                        Span.styled(fit(remote.name(), nameWidth), Style.EMPTY.fg(theme.reference()))));
                int room = inner - nameWidth - 3;
                if (remote.blocked()) {
                    spans.add(Span.styled(" ✗ blocked", Style.EMPTY.fg(theme.error())));
                    room -= 10;
                }
                spans.add(Span.styled(" " + fit(GitSetting.masked(remote.url()), Math.max(4, room)), theme.label()));
                lines.add(selectable(spans, selected, inner));
                remote.pushUrl()
                        .ifPresent(push -> lines.add(line(
                                "   push " + fit(GitSetting.masked(push), Math.max(4, inner - 9)), theme.label())));
            }
            List<RepoPopup.RemoteSuggestion> offered = remotes.offered();
            for (int index = 0; index < offered.size(); index++) {
                RepoPopup.RemoteSuggestion suggestion = offered.get(index);
                boolean selected = cursor == list.list().size() + index;
                lines.add(selectable(
                        List.of(
                                marker(selected),
                                Span.styled("+ " + suggestion.name(), Style.EMPTY.fg(theme.success())),
                                Span.styled(
                                        " "
                                                + fit(
                                                        suggestion.why(),
                                                        Math.max(
                                                                4,
                                                                inner
                                                                        - suggestion
                                                                                .name()
                                                                                .length()
                                                                        - 6)),
                                        theme.label())),
                        selected,
                        inner));
            }
            if (lines.isEmpty()) {
                lines.add(line(" No remote: a adds one.", theme.label()));
            }
            // The cursor's row is counted among the remotes' rows, a push address under one takes a line of its own
            int cursorLine = 0;
            for (int index = 0; index < Math.min(cursor, list.list().size()); index++) {
                cursorLine += list.list().get(index).pushUrl().isPresent() ? 2 : 1;
            }
            cursorLine += Math.max(0, cursor - list.list().size());
            window(lines, cursorLine, Math.max(1, readerRows(height) - 5)).forEach(row -> rows.add(lineElement(row)));
        }
        list.typed().ifPresent(input -> {
            rows.add(lineElement(Line.empty()));
            rows.addAll(inputRows(input, inner));
        });
        listFooter(list, "Asking git to change the remotes", rows, inner);
        return listDialog(" Remotes ", rows, inner, width, height);
    }

    /** The cells the state of the agents takes in a row, with a space after it: none without an agent. */
    private static int agentColumn(Stream<AgentQuestion> runs) {
        return runs.mapToInt(run -> CharWidth.of(agentState(run)) + 1).max().orElse(0);
    }

    /** How an agent stands, as the agents screen says it. */
    private static String agentState(AgentQuestion run) {
        return run.status().symbol() + " " + run.status().word();
    }

    private Span agentState(Optional<AgentQuestion> run, int width) {
        return run.map(there -> Span.styled(fit(agentState(there), width), agentView.agentStyle(there.status())))
                .orElseGet(() -> Span.raw(" ".repeat(width)));
    }

    /** The worktrees, the main one first: the one on screen is marked, and an agent there says how it stands. */
    private Element worktreesDialog(RepoPopup.Worktrees worktrees, AgentState agents, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 80);
        RepoPopup.ListState<GitWorktree> list = worktrees.list();
        List<Element> rows = new ArrayList<>();
        list.failure().ifPresent(message -> rows.add(lineElement(failure("Cannot list the worktrees: " + message))));
        if (list.items().isEmpty() && list.failure().isEmpty()) {
            rows.add(lineElement(pending("Asking git for the worktrees")));
        } else if (list.items().isPresent()) {
            List<Line> lines = new ArrayList<>();
            int cursor = worktrees.cursor();
            int longest = list.list().stream()
                    .mapToInt(worktree -> CharWidth.of(worktree.what()))
                    .max()
                    .orElse(4);
            int branchWidth = Math.min(longest + 1, Math.max(8, inner / 3));
            List<Optional<AgentQuestion>> there = list.list().stream()
                    .map(worktree ->
                            agents.in(worktrees.folder(worktree)).stream().findFirst())
                    .toList();
            int agentWidth = agentColumn(there.stream().flatMap(Optional::stream));
            boolean marks = !worktrees.marked().isEmpty();
            int boxWidth = marks ? CHECKBOX_WIDTH : 0;
            for (int index = 0; index < list.list().size(); index++) {
                GitWorktree worktree = list.list().get(index);
                boolean selected = index == cursor;
                List<Span> spans = new ArrayList<>(List.of(marker(selected)));
                // Once a worktree is marked, every row keeps a column for the box so the names stay aligned
                if (marks) {
                    boolean removable = !worktrees.kept(worktree)
                            && there.get(index).flatMap(AgentState::keeps).isEmpty();
                    spans.add(checkbox(worktrees.isMarked(worktree), removable));
                }
                spans.add(Span.styled(worktrees.isHere(worktree) ? "● " : "  ", Style.EMPTY.fg(theme.accent())));
                spans.add(Span.styled(fit(worktree.what(), branchWidth), Style.EMPTY.fg(theme.reference())));
                spans.add(agentState(there.get(index), agentWidth));
                String tags = (worktree.main() ? " main" : "")
                        + (worktree.locked().isPresent() ? " locked" : "")
                        + (worktree.prunable().isPresent() ? " ✗ gone" : "");
                spans.add(Span.styled(tags, theme.label()));
                spans.add(Span.raw(" "
                        + fit(
                                worktree.path().toString(),
                                Math.max(4, inner - boxWidth - branchWidth - agentWidth - tags.length() - 5))));
                lines.add(selectable(spans, selected, inner));
            }
            window(lines, cursor, Math.max(1, readerRows(height) - 5)).forEach(row -> rows.add(lineElement(row)));
        }
        list.typed().ifPresent(input -> {
            rows.add(lineElement(Line.empty()));
            rows.addAll(inputRows(input, inner));
            String branch = input.value(0);
            if (!branch.isEmpty()) {
                String where = worktrees.folderFor(branch).map(Object::toString).orElse("");
                rows.add(lineElement(line(
                        fit(" " + (worktrees.branches().contains(branch) ? "" : "new branch · ") + where, inner),
                        theme.label())));
            }
        });
        listFooter(
                list,
                worktrees
                        .progress()
                        .map(progress -> progress.done() + " of " + progress.total() + " done")
                        .orElse("Asking git to change the worktrees"),
                rows,
                inner);
        return listDialog(" Worktrees ", rows, inner, width, height);
    }

    /**
     * The run-workflow form: each field's name, whether it is required and its description, then its value: text with
     * the cursor in the focused field, or a choice between arrows.
     */
    private Element dispatchDialog(RepoPopup.Dispatch dispatch, int width, int height) {
        int room = readerTextWidth(width) - 1;
        List<Line> rows = new ArrayList<>();
        int focusLine = 0;
        if (dispatch.form().isEmpty()) {
            rows.add(dispatch.failure()
                    .map(this::failure)
                    .orElseGet(() -> pending("Reading the trigger of " + dispatch.name())));
        } else {
            WorkflowDispatch form = dispatch.form().get();
            rows.add(line(
                    " " + form.workflow().file() + (form.inputs().isEmpty() ? " · no inputs" : ""), theme.label()));
            for (int index = 0; index < dispatch.fields().size(); index++) {
                RepoPopup.Dispatch.Field field = dispatch.fields().get(index);
                boolean focused = index == dispatch.focus() && dispatch.writing();
                rows.add(Line.empty());
                if (index == dispatch.focus()) {
                    focusLine = rows.size();
                }
                String about = field.description().isBlank() ? "" : "  " + field.description();
                rows.add(Line.from(
                        Span.raw(" "),
                        Span.styled(
                                field.name() + (field.required() ? " *" : ""),
                                focused ? Style.EMPTY.fg(theme.accent()).bold() : Style.EMPTY.bold()),
                        Span.styled(fit(about, Math.max(0, room - CharWidth.of(field.name()) - 4)), theme.label())));
                rows.add(field.choice() ? choiceLine(field, focused) : textLine(field.text(), focused, room));
            }
        }
        dispatch.note()
                .ifPresent(note -> rows.add(Line.from(
                        Span.raw(" "),
                        Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()),
                        Span.raw(note))));
        int visible = Math.max(1, height - 2 - 2 - 2);
        List<Element> elements = new ArrayList<>();
        elements.add(lines(window(rows, focusLine + 1, visible)));
        elements.add(lineElement(Line.empty()));
        elements.add(lineElement(line(
                dispatch.form().isPresent()
                        ? " tab next field · ←→ choose · ctrl+s done, then enter to run · esc cancel"
                        : " esc close",
                theme.label())));
        return popup(" Run " + dispatch.name() + " ", elements)
                .width(readerWidth(width))
                .length(Math.min(height - 2, rows.size() + 4));
    }

    /** One line of text, the cursor shown when the field has the focus. */
    private Line textLine(PullPopup.Title text, boolean focused, int room) {
        if (!focused) {
            return Line.from(Span.raw("   "), Span.raw(fit(text.text(), room - 2)));
        }
        return cursorLine("   ", text, room - 2);
    }

    /**
     * Text on one line of {@code room} columns, scrolled sideways so its cursor stays in view: the start of a long text
     * goes first, then its end.
     */
    private Line cursorLine(String indent, PullPopup.Title text, int room) {
        String before = end(text.text().substring(0, text.cursor()), room - 1);
        String after = text.text().substring(text.cursor());
        String atCursor = after.isEmpty() ? " " : after.substring(0, after.offsetByCodePoints(0, 1));
        String rest = after.isEmpty() ? "" : after.substring(atCursor.length());
        int left = room - CharWidth.of(before) - CharWidth.of(atCursor);
        rest = CharWidth.of(rest) > left ? fit(rest, Math.max(0, left)).stripTrailing() : rest;
        return Line.from(
                Span.raw(indent),
                Span.styled(before, Style.EMPTY.bold()),
                Span.styled(atCursor, theme.selected()),
                Span.styled(rest, Style.EMPTY.bold()));
    }

    /** The longest end of {@code text} that fits in {@code room} columns, wide characters counted as two. */
    static String end(String text, int room) {
        int start = text.length();
        while (start > 0) {
            int previous = text.offsetByCodePoints(start, -1);
            if (CharWidth.of(text.substring(previous)) > room) {
                break;
            }
            start = previous;
        }
        return text.substring(start);
    }

    /** A choice between arrows, with how many options there are. */
    private Line choiceLine(RepoPopup.Dispatch.Field field, boolean focused) {
        Style arrows = focused ? Style.EMPTY.fg(theme.accent()).bold() : theme.label();
        return Line.from(
                Span.raw("   "),
                Span.styled("‹ ", arrows),
                Span.styled(field.value(), focused ? theme.selected() : Style.EMPTY.bold()),
                Span.styled(" ›", arrows),
                Span.styled(
                        "  " + (field.option() + 1) + " of " + field.options().size(), theme.label()));
    }

    /** A run: its facts, then its jobs without their steps and its artifacts, which scroll together. */
    private Element runDialog(RepoPopup.Run popup, int width, int height, Instant now) {
        WorkflowRun run = popup.run();
        int inner = readerWidth(width) - 4;
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(Line.from(Span.styled(" " + fit(run.title(), inner - 1), Style.EMPTY.bold()))));
        elements.add(lineElement(Line.from(Span.raw(""))));
        elements.add(lineElement(Line.from(
                runLabel("Status"),
                Span.styled(
                        checkSymbol(run.outcome()) + " " + run.state(),
                        checkStyle(run.outcome()).bold()),
                Span.styled(
                        run.took().map(took -> " · took " + took(took)).orElse("")
                                + (run.attempt() > 1 ? " · attempt " + run.attempt() : "")
                                + (popup.artifacts().rows().isEmpty()
                                        ? ""
                                        : " · "
                                                + plural(
                                                        String.valueOf(popup.artifacts()
                                                                .rows()
                                                                .size()),
                                                        "artifact")),
                        theme.label()))));
        elements.add(lineElement(runFact(
                "Started",
                ago(run.startedAt(), now)
                        + (run.event().isBlank() ? "" : " · " + run.event())
                        + (run.actor().isBlank() ? "" : " by " + run.actor()),
                inner)));
        elements.add(lineElement(
                runFact("Branch", run.branch() + (run.sha().isEmpty() ? "" : " · commit " + run.shortSha()), inner)));
        if (!run.path().isBlank()) {
            elements.add(lineElement(runFact("Workflow", run.path(), inner)));
        }
        elements.add(lineElement(Line.from(Span.raw(""))));
        // The popup's border and margin, and its key line
        elements.add(lines(runSections(popup, Math.max(1, height - 5 - elements.size()), inner, now)));
        elements.add(lineElement(line(
                popup.artifacts().cursor().isPresent()
                        ? " o download in the browser · r refresh · esc close"
                        : " enter steps" + cancelKey(run) + " · R re-run · o browser · r refresh · esc close",
                theme.label())));
        return popup(" " + run.workflow() + " #" + run.number() + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** The jobs of a run, then its artifacts, each under a heading: the {@code room} lines around the cursor. */
    private List<Line> runSections(RepoPopup.Run popup, int room, int inner, Instant now) {
        // Laid out only when on screen: a matrix can have hundreds of jobs, each with its artifacts
        List<Supplier<Line>> all = new ArrayList<>();
        int cursor = 0;
        all.add(() -> runHeading("Jobs", popup.jobs().map(AppView::jobCounts).orElse("")));
        if (popup.jobs().filter(jobs -> !jobs.isEmpty()).isEmpty()) {
            runRows(popup, 1, inner).forEach(row -> all.add(() -> row));
        } else {
            for (RepoPopup.Run.Row row : popup.rows()) {
                boolean selected = popup.artifacts().cursor().isEmpty() && row.job() == popup.cursor();
                cursor = selected ? all.size() : cursor;
                all.add(() -> runRow(popup, row, selected, inner));
            }
            popup.failure().ifPresent(message -> all.add(() -> failure(message)));
        }
        all.add(() -> Line.from(Span.raw("")));
        RepoPopup.Run.Artifacts artifacts = popup.artifacts();
        all.add(() -> runHeading(
                "Artifacts", artifacts.list().map(list -> " " + list.size()).orElse("")));
        for (int index = 0; index < artifacts.rows().size(); index++) {
            RunArtifact artifact = artifacts.rows().get(index);
            boolean selected = artifacts.cursor().equals(OptionalInt.of(index));
            cursor = selected ? all.size() : cursor;
            all.add(() -> artifactRow(artifact, selected, inner, now));
        }
        if (artifacts.failure().isPresent()) {
            all.add(() ->
                    failure("Cannot read the artifacts: " + artifacts.failure().get()));
        } else if (artifacts.list().isEmpty()) {
            all.add(() -> pending("Asking GitHub for the artifacts"));
        }
        int start = windowStart(all.size(), cursor, room);
        return all.subList(start, Math.min(all.size(), start + room)).stream()
                .map(Supplier::get)
                .toList();
    }

    private Line runHeading(String title, String count) {
        return Line.from(Span.styled(" " + title, Style.EMPTY.bold()), Span.styled(count, theme.label()));
    }

    /** An artifact: its name, the size of its archive and how long GitHub keeps it. */
    private Line artifactRow(RunArtifact artifact, boolean selected, int inner, Instant now) {
        boolean expired = artifact.expiredAt(now);
        int name = Math.max(8, inner - 27);
        return selectable(
                List.of(
                        marker(selected),
                        Span.styled(pad(fit(artifact.name(), name - 1), name), expired ? theme.label() : Style.EMPTY),
                        Span.styled(padLeft(size(artifact.size()), 8), theme.label()),
                        Span.styled(padLeft(expiry(artifact, now), 16), theme.label())),
                selected,
                inner);
    }

    private static String expiry(RunArtifact artifact, Instant now) {
        if (artifact.expiredAt(now)) {
            return "expired";
        }
        if (artifact.expiresAt().equals(Instant.EPOCH)) {
            return "";
        }
        Duration left = Duration.between(now, artifact.expiresAt());
        return "expires in "
                + (left.toDays() > 0 ? left.toDays() + "d" : left.toHours() > 0 ? left.toHours() + "h" : "<1h");
    }

    private static final int RUN_LABEL_WIDTH = 11;

    private Span runLabel(String label) {
        return Span.styled(pad(" " + label, RUN_LABEL_WIDTH), theme.label());
    }

    private Line runFact(String label, String value, int inner) {
        return Line.from(runLabel(label), Span.raw(fit(value, Math.max(8, inner - RUN_LABEL_WIDTH))));
    }

    /** How many jobs there are, and how many of them failed or still run. */
    private static String jobCounts(List<RunJob> jobs) {
        long failed = jobs.stream()
                .filter(job -> job.outcome() == Check.Outcome.FAILING)
                .count();
        long pending = jobs.stream()
                .filter(job -> job.outcome() == Check.Outcome.PENDING)
                .count();
        return " " + jobs.size() + (failed > 0 ? " · " + failed + " failed" : "")
                + (pending > 0 ? " · " + pending + " not finished" : "");
    }

    /** The jobs of a run, the steps of the unfolded ones under them. */
    private Element runStepsDialog(RepoPopup.Run popup, int width, int height, Instant now) {
        WorkflowRun run = popup.run();
        int inner = readerWidth(width) - 4;
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(Line.from(
                Span.raw(" "),
                Span.styled(checkSymbol(run.outcome()) + " ", checkStyle(run.outcome())),
                Span.styled(fit(run.title(), Math.max(8, inner - 2)), Style.EMPTY.bold()))));
        elements.add(lineElement(line(
                " " + run.state() + " · " + run.event() + " · " + run.branch() + " · "
                        + ago(run.startedAt(), now)
                        + run.took().map(took -> " · took " + took(took)).orElse(""),
                theme.label())));
        // The popup's border and margin, its title, facts and key lines
        elements.add(lines(runRows(popup, Math.max(1, height - 7), inner)));
        elements.add(lineElement(line(
                " enter log · ←→ steps" + cancelKey(run) + " · R re-run · o browser · r refresh · esc back",
                theme.label())));
        return popup(" " + run.workflow() + " #" + run.number() + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** The rows of a run around the cursor, in {@code room} lines. */
    private List<Line> runRows(RepoPopup.Run popup, int room, int inner) {
        List<Line> rows = new ArrayList<>();
        if (popup.jobs().isEmpty()) {
            rows.add(popup.failure()
                    .map(message -> failure("Cannot read the jobs: " + message))
                    .orElseGet(() -> pending("Asking GitHub for the jobs")));
        } else {
            List<RunJob> jobs = popup.jobs().get();
            if (jobs.isEmpty()) {
                rows.add(line(
                        popup.run().awaitsApproval()
                                ? "Its jobs start once a maintainer approves it: a on the actions tab."
                                : "This run has no jobs.",
                        theme.label()));
            }
            List<RepoPopup.Run.Row> all = popup.rows();
            int cursor = all.indexOf(new RepoPopup.Run.Row(popup.cursor(), popup.step()));
            int shown = Math.max(1, room - popup.failure().map(message -> 1).orElse(0));
            int start = windowStart(all.size(), cursor, shown);
            for (int index = start; index < Math.min(all.size(), start + shown); index++) {
                rows.add(runRow(popup, all.get(index), index == cursor, inner));
            }
            popup.failure().ifPresent(message -> rows.add(failure(message)));
        }
        return rows;
    }

    /** A job, marked when its steps show, or one of its steps, set in under it. */
    private Line runRow(RepoPopup.Run popup, RepoPopup.Run.Row row, boolean selected, int inner) {
        RunJob job = popup.jobs().orElseThrow().get(row.job());
        if (row.step().isEmpty()) {
            String fold = !popup.stepsShown()
                    ? ""
                    : job.steps().isEmpty() ? "  " : popup.unfolded().contains(job.name()) ? "▾ " : "▸ ";
            int name = Math.max(8, inner - 13 - fold.length());
            return selectable(
                    List.of(
                            marker(selected),
                            Span.styled(fold, theme.label()),
                            Span.styled(checkSymbol(job.outcome()) + " ", checkStyle(job.outcome())),
                            Span.raw(pad(fit(job.name(), name - 1), name)),
                            Span.styled(padLeft(job.took().map(AppView::took).orElse(job.state()), 9), theme.label())),
                    selected,
                    inner);
        }
        RunJob.Step step = job.steps().get(row.step().getAsInt());
        int name = Math.max(8, inner - 17);
        return selectable(
                List.of(
                        marker(selected),
                        Span.raw("    "),
                        Span.styled(checkSymbol(step.outcome()) + " ", checkStyle(step.outcome())),
                        Span.styled(
                                pad(fit(step.name(), name - 1), name),
                                step.outcome() == Check.Outcome.FAILING ? Style.EMPTY : theme.label()),
                        Span.styled(padLeft(step.took().map(AppView::took).orElse(step.state()), 9), theme.label())),
                selected,
                inner);
    }

    /** Every check of the pull request's head commit, failing ones first. */
    private Element checksDialog(PullPopup.Checks popup, PullScreen pull, int width, int height) {
        int inner = readerWidth(width) - 4;
        List<Element> elements = new ArrayList<>();
        List<Line> rows = new ArrayList<>();
        int cursorLine = 0;
        if (pull.checks().isEmpty()) {
            elements.add(lineElement(line(" #" + pull.number(), theme.label())));
            rows.add(pull.failure(PullScreen.Part.CHECKS)
                    .map(message -> failure("Cannot read the checks: " + message))
                    .orElseGet(() -> pending("Asking GitHub for the checks")));
        } else {
            PullDetail.Checks checks = pull.checks().get();
            List<Span> counts = new ArrayList<>(List.of(Span.raw(" ")));
            counts.addAll(countSpans(checks));
            elements.add(lineElement(Line.from(counts)));
            checks.failure().ifPresent(message -> rows.add(warning("Cannot read every check: " + message)));
            checks.approval().ifPresent(approval -> rows.addAll(heldRuns(approval, inner)));
            if (checks.items().isEmpty() && checks.approval().isEmpty()) {
                rows.add(line("No checks reported for this commit.", theme.label()));
            }
            int cursor = Math.min(popup.cursor(), Math.max(0, checks.items().size() - 1));
            cursorLine = rows.size() + cursor;
            int stateWidth = checkStateWidth(checks.items(), inner);
            int nameWidth = Math.max(8, inner - 2 - 2 - stateWidth - 9);
            for (int index = 0; index < checks.items().size(); index++) {
                Check check = checks.items().get(index);
                boolean selected = index == cursor;
                // Without a duration, the state may run on into its column
                int columns = stateWidth + (check.took().isPresent() ? 0 : 9);
                rows.add(selectable(
                        List.of(
                                marker(selected),
                                Span.styled(checkSymbol(check.outcome()) + " ", checkStyle(check.outcome())),
                                Span.raw(pad(fit(check.name(), nameWidth - 1), nameWidth)),
                                Span.styled(pad(fit(check.state(), columns - 1), columns), theme.label()),
                                Span.styled(
                                        check.took()
                                                .map(took -> padLeft(took(took), 9))
                                                .orElse(""),
                                        theme.label())),
                        selected,
                        inner));
            }
        }
        int room = Math.max(1, height - 2 - 2 - 2);
        elements.add(lines(window(rows, cursorLine, room)));
        boolean job = pull.checks()
                .filter(checks -> !checks.items().isEmpty())
                .map(checks -> checks.items()
                        .get(Math.min(popup.cursor(), checks.items().size() - 1))
                        .jobId()
                        .isPresent())
                .orElse(false);
        String approve = pull.checks().flatMap(PullDetail.Checks::approval).isPresent() ? " · a approve runs" : "";
        elements.add(lineElement(line(
                (job ? " enter log ·" : "") + " R re-run · o browser" + approve + " · r refresh · esc close",
                theme.label())));
        return popup(" Checks of #" + pull.number() + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** Whether : hands the failed job whose log is on screen to a coding agent, which reads the clone. */
    private static boolean jobOffered(AppState state) {
        return state.open().path().isPresent() && JobBrief.shown(state).isPresent();
    }

    /**
     * The log of a job, from its first error when it has one; ← and → jump between its steps. {@code agent} is whether
     * : hands the job to a coding agent.
     */
    private Element logDialog(TextSearch search, LogView log, boolean agent, int width, int height) {
        List<Element> elements = new ArrayList<>();
        int visible = readerRows(height);
        Optional<Line> searching = Optional.empty();
        String position = "";
        if (log.lines().isPresent()) {
            LogText.Layout layout = log.layout(readerTextWidth(width));
            List<LogText.Row> rows = layout.rows();
            if (!TextSearch.searchable(log)) search = TextSearch.NONE;
            String place = TextSearch.logPlace(log);
            var plain = search.place().equals(place) ? TextSearch.logRows(rows) : List.<CommentText.Row>of();
            var matches = TextSearch.marked(plain, search.marks(place, ""));
            searching = searchLine(search, place, plain, readerTextWidth(width));
            String errors = layout.errors().isEmpty()
                    ? ""
                    : " · " + plural(String.valueOf(layout.errors().size()), "error");
            String dropped = log.dropped() > 0 ? " · the first " + log.dropped() + " lines left out" : "";
            int start = Clamp.to(log.scroll(), rows.size() - visible);
            OptionalInt at = layout.stepAt(start);
            String step = at.isEmpty()
                    ? ""
                    : " · step " + (at.getAsInt() + 1) + " of " + log.steps().size() + ": "
                            + log.steps().get(at.getAsInt());
            int count = log.lines().get().size() - layout.stepStarts().size();
            elements.add(lineElement(log.note()
                    .map(note -> line(fit(" " + note.text(), readerTextWidth(width)), theme.label()))
                    .orElseGet(() -> line(
                            fit(
                                    " " + plural(String.valueOf(count), "line") + errors + dropped + step,
                                    readerTextWidth(width)),
                            theme.label()))));
            int end = Math.min(rows.size(), start + visible);
            List<Line> text = new ArrayList<>();
            for (int index = start; index < end; index++) {
                LogText.Row row = rows.get(index);
                boolean selected = log.selection()
                        .filter(range -> range.contains(row.line()))
                        .isPresent();
                boolean cursor = row.line() >= 0
                        && log.selection()
                                .filter(range -> range.cursor() == row.line())
                                .isPresent()
                        && (index == start || layout.lineStarts().get(row.line()) == index);
                List<Span> spans = new ArrayList<>();
                spans.add(Span.raw(cursor ? "›" : " "));
                spans.addAll(found(
                        List.of(Span.styled(row.text(), selected ? theme.selected() : logStyle(row.kind()))),
                        matches.get(index)));
                text.add(Line.from(spans));
            }
            elements.add(lines(text));
            position = rows.size() > visible ? "  lines %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
        } else if (log.live().isPresent()) {
            position = followedSteps(log, width, visible, elements);
        } else {
            elements.add(lineElement(line(" " + log.title(), theme.label())));
            elements.add(lines(List.of(log.failure()
                    .map(message -> failure("Cannot read the log: " + message))
                    .orElseGet(() -> pending("Asking GitHub for the log")))));
        }
        List<String> choices = log.live().isPresent()
                ? List.of(" ↑↓ scroll · end follow · o browser · esc back")
                : log.selection().isPresent()
                        ? List.of(" ↑↓ select · y copy · o browser · esc clear", " ↑↓ select · y copy · esc clear")
                        : agent
                                ? List.of(
                                        " ↑↓ scroll · ←→ step · y copy · : explain or fix · o browser · esc back",
                                        " ↑↓ scroll · ←→ step · y copy · : explain or fix · esc back",
                                        " ↑↓ scroll · y copy · : explain or fix · esc back")
                                : List.of(
                                        " ↑↓ scroll · ←→ step · y copy · o browser · esc back",
                                        " ↑↓ scroll · ←→ step · y copy · esc back");
        int room = readerTextWidth(width) - CharWidth.of(position);
        String keys = choices.stream()
                .filter(choice -> CharWidth.of(choice) <= room)
                .findFirst()
                .orElse(choices.getLast());
        String footer =
                TextSearch.searchable(log) ? withFind(keys + position, readerTextWidth(width)) : keys + position;
        elements.add(lineElement(searching.orElseGet(() -> line(footer, theme.label()))));
        return popup(" " + log.title() + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** The keys of a log: a job that runs shows its steps, and End follows them. */
    private static List<KeyMap.Hint> logHints(LogView log, boolean agent) {
        if (log.live().isPresent()) {
            return KeyMap.FOLLOW_HINTS;
        }
        List<KeyMap.Hint> hints = agent ? KeyMap.FAILED_LOG_HINTS : KeyMap.LOG_HINTS;
        return log.selection().isEmpty() ? hints : KeyMap.selecting(hints);
    }

    /**
     * The steps of a job that still runs, the one running kept in view while the view tracks it. The log opens once the
     * job has finished; a failure to read the job shows above the steps, which stay as they were last read. Gives the
     * steps shown, for the line of keys, when they do not all fit.
     */
    private String followedSteps(LogView log, int width, int visible, List<Element> elements) {
        RunJob job = log.live().get();
        String tracking = log.tracking() ? " · following" : " · paused, end follows";
        elements.add(lineElement(line(
                fit(" " + job.state() + tracking + " · the log opens once the job finishes", readerTextWidth(width)),
                theme.label())));
        int room = visible;
        int start = Math.max(0, log.scroll());
        if (log.failure().isPresent()) {
            elements.add(
                    lineElement(failure("Cannot read the job: " + log.failure().get())));
            // Its row is taken from the steps, at the top while the last ones are followed
            room = Math.max(1, visible - 1);
            start += log.tracking() ? 1 : 0;
        }
        List<Line> rows = new ArrayList<>();
        List<RunJob.Step> all = job.steps();
        start = Math.min(start, Math.max(0, all.size() - room));
        int end = Math.min(all.size(), start + room);
        for (RunJob.Step step : all.subList(start, end)) {
            rows.add(Line.from(
                    Span.raw(" "),
                    Span.styled(checkSymbol(step.outcome()) + " ", checkStyle(step.outcome())),
                    Span.styled(step.name(), step.outcome() == Check.Outcome.FAILING ? Style.EMPTY : theme.label()),
                    Span.styled("  " + step.took().map(AppView::took).orElse(step.state()), theme.label())));
        }
        if (all.isEmpty()) {
            rows.add(pending("No step has started yet"));
        }
        elements.add(lines(rows));
        return all.size() > room ? "  steps %d–%d of %d".formatted(start + 1, end, all.size()) : "";
    }

    private Style logStyle(LogText.Kind kind) {
        return switch (kind) {
            case STEP -> Style.EMPTY.bold();
            case FAILED_STEP -> Style.EMPTY.fg(theme.error()).bold();
            case GROUP -> Style.EMPTY.fg(theme.accent()).bold();
            case ERROR -> Style.EMPTY.fg(theme.error());
            case WARNING -> Style.EMPTY.fg(theme.warning());
            case NOTICE, TEXT -> Style.EMPTY;
            case COMMAND -> theme.label();
        };
    }

    // Inbox

    /** The inbox: what runs or was reported, the threads, then the one under the cursor in full. */
    private Column inbox(Inbox inbox, int bodyRows, int inner, Instant now) {
        List<Element> parts = new ArrayList<>();
        Line status = inboxStatus(inbox);
        if (status.isEmpty() && !inbox.triage().marked().isEmpty()) {
            int marked = inbox.triage().marked().size();
            status = Line.from(
                    marker(false, true),
                    Span.raw(" "),
                    Span.raw(plural(String.valueOf(marked), "notification") + " marked"));
        }
        int free = bodyRows;
        if (!status.isEmpty()) {
            parts.add(cut(Text.from(status)).length(1));
            free -= 1;
        }
        Optional<Notification> selected = inbox.selected();
        boolean showDetail = selected.isPresent() && free - DETAIL_ROWS >= 1 + TILE_ROWS;
        int room = Math.max(1, free - (showDetail ? DETAIL_ROWS : 0) - TILE_ROWS);
        List<Line> lines = new ArrayList<>();
        ListFilter filter = inbox.filter();
        List<Notification> rows = inbox.rows();
        if (rows.isEmpty()) {
            lines.add(inboxEmpty(inbox));
        } else {
            int cursor = inbox.clampedCursor();
            for (int index = 0; index < rows.size(); index++) {
                Notification thread = rows.get(index);
                lines.add(inboxRow(thread, index == cursor, inbox.isMarked(thread), inner, now));
            }
            lines = new ArrayList<>(window(lines, cursor, Math.max(1, room - (filter.active() ? 1 : 0))));
        }
        if (filter.active()) {
            lines.add(0, filterLine(filter.keyword(), filter.typing(), Inbox.QUALIFIERS, inner));
        }
        parts.add(tile(inbox.unreadOnly() ? "Unread" : "Inbox", inboxNote(inbox), true, lines(lines))
                .fill());
        if (showDetail) {
            parts.add(inboxDetail(selected.get(), now));
        }
        return column(parts.toArray(Element[]::new)).fill();
    }

    /** The count after the tile's title: how many are listed and unread, and the order when it is not GitHub's. */
    private static String inboxNote(Inbox inbox) {
        if (inbox.threads().isEmpty()) {
            return "";
        }
        String listed = inbox.allRows().size() + (inbox.more() ? "+" : "");
        String count =
                inbox.filter().keyword().isEmpty() ? listed : inbox.rows().size() + " of " + listed;
        String unread = inbox.unreadOnly() ? "" : " · " + inbox.unread() + " unread";
        return count
                + unread
                + (inbox.sort() == InboxSort.NEWEST
                        ? ""
                        : " · " + inbox.sort().label().toLowerCase(Locale.ROOT))
                + (inbox.loading() ? " ⋯" : "");
    }

    /** The change running and what the last one reported; a failure to read or a missing sign in. */
    private Line inboxStatus(Inbox inbox) {
        Inbox.Triage triage = inbox.triage();
        if (triage.proposed().isPresent()) {
            return Line.empty();
        }
        if (triage.running().isPresent()) {
            Inbox.Triage.Running running = triage.running().get();
            return pending(running.operation().progressive() + " "
                    + plural(String.valueOf(running.count()), "notification") + " …");
        }
        if (triage.note().isPresent()) {
            return Line.from(Span.raw(" ")).append(noteLine(triage.note().get()));
        }
        if (inbox.signIn()) {
            return Line.from(
                    Span.styled(" ! ", Style.EMPTY.fg(theme.warning()).bold()),
                    Span.raw("Sign in to see your inbox: run gh auth login, or set GH_TOKEN, then press r."));
        }
        if (inbox.failure().isPresent()) {
            return Line.from(Span.raw(" ")).append(failure(inbox.failure().get()));
        }
        return Line.empty();
    }

    /** What the list shows instead of threads. */
    private Line inboxEmpty(Inbox inbox) {
        if (inbox.threads().isEmpty()) {
            return inbox.loading() || !inbox.asked()
                    ? pending("Asking GitHub for your notifications")
                    : line("Not read: r tries again", theme.label());
        }
        if (!inbox.allRows().isEmpty()) {
            return line("Nothing matches \"" + inbox.filter().keyword() + "\".", theme.label());
        }
        return line(
                inbox.unreadOnly() ? "No unread notifications. c lists the read ones too." : "Inbox zero.",
                theme.label());
    }

    /**
     * The cursor marker and an asterisk for a marked thread, then a dot for an unread one, what it is about, its number and
     * title, why it is there, its repository and age. An unread title is bold; a read row steps back whole, its age
     * too, so the two read apart at a glance, with or without colour.
     */
    private Line inboxRow(Notification thread, boolean selected, boolean marked, int inner, Instant now) {
        int repoWidth = Math.min(28, Math.max(12, inner / 4));
        int fixed = 2 + 2 + INBOX_KIND_WIDTH + NUMBER_WIDTH + repoWidth + AGE_WIDTH;
        int reasonWidth = inner - fixed - INBOX_REASON_WIDTH >= MIN_TITLE_WIDTH ? INBOX_REASON_WIDTH : 0;
        int titleWidth = Math.max(1, inner - fixed - reasonWidth);
        String number = thread.number().isPresent() ? "#" + thread.number().getAsInt() : "";
        int overflow = Math.max(0, CharWidth.of(number) + 1 - NUMBER_WIDTH);
        List<Span> spans = new ArrayList<>(List.of(
                marker(selected, marked),
                Span.styled(
                        thread.unread() ? "● " : "  ",
                        Style.EMPTY.fg(theme.accent()).bold()),
                Span.styled(pad(thread.subject().tag(), INBOX_KIND_WIDTH), theme.label()),
                Span.styled(pad(number, NUMBER_WIDTH + overflow), theme.label()),
                Span.styled(
                        fit(thread.title(), Math.max(1, titleWidth - 1 - overflow)) + " ",
                        thread.unread() ? Style.EMPTY.bold() : theme.label())));
        if (reasonWidth > 0) {
            spans.add(Span.styled(pad(fit(thread.reasonWord(), reasonWidth - 1), reasonWidth), theme.label()));
        }
        spans.add(Span.styled(fit(thread.repo().fullName(), repoWidth - 1) + " ", theme.label()));
        spans.add(Span.styled(
                padLeft(age(thread.updatedAt(), now), AGE_WIDTH),
                thread.unread() ? ageStyle(thread.updatedAt(), now) : theme.label()));
        return selectable(spans, selected, inner);
    }

    private static final int INBOX_KIND_WIDTH = 8;
    private static final int INBOX_REASON_WIDTH = 10;

    /** Title, facts and link of the thread under the cursor: the whole record, since the row cuts it short. */
    private Element inboxDetail(Notification thread, Instant now) {
        String number = thread.number().isPresent() ? "#" + thread.number().getAsInt() + "  " : "";
        List<Line> lines = List.of(
                Line.from(Span.styled(number + thread.title(), Style.EMPTY.bold())),
                Line.from(
                        thread.unread()
                                ? Span.styled(
                                        "● unread",
                                        Style.EMPTY.fg(theme.accent()).bold())
                                : Span.styled("read", theme.label()),
                        Span.styled(
                                " · "
                                        + String.join(
                                                " · ",
                                                thread.reasonText(),
                                                thread.subject().noun(),
                                                thread.repo().fullName(),
                                                ago(thread.updatedAt(), now)),
                                theme.label())),
                link(thread.url()));
        return fitted("Selected", "", false, lines);
    }

    /** The query of the Search tab. The results under one changed and not sent are those of the query before it. */
    private Line queryLine(ListFilter draft, String sent, List<String> qualifiers, int inner) {
        if (draft.typing()) {
            return filterLine(draft.keyword(), true, qualifiers, inner);
        }
        String note = draft.keyword().equals(sent) ? "" : "  not searched yet";
        List<Span> spans =
                new ArrayList<>(filterLine(end(draft.keyword(), inner - 3 - note.length()), false, qualifiers, inner)
                        .spans());
        spans.add(Span.styled(note, theme.label()));
        return Line.from(spans);
    }

    private Element search(GlobalSearch search, int bodyRows, int inner, Instant now) {
        if (search.code().shown()) {
            return codeSearch(search.code(), search.note(), bodyRows, inner);
        }
        List<Line> lines = new ArrayList<>();
        ListFilter draft = search.draft();
        Line field = draft.active()
                ? queryLine(draft, search.query(), GlobalSearch.QUALIFIERS, inner)
                : line("/ Type a GitHub query", theme.label());
        lines.add(field);
        String count = "";
        if (search.query().isEmpty()) {
            lines.add(line("  e.g. is:pr author:@me label:bug", theme.label()));
            lines.add(line("  c searches code instead", theme.label()));
        } else if (search.results() instanceof Items.Ready ready) {
            count = ready.items().size()
                    + (ready.total().isPresent() ? " of " + ready.total().getAsInt() : "");
            Optional<Line> status = bulkStatus(search.bulk());
            if (status.isPresent()) lines.add(status.get());
            else if (search.loading()) lines.add(pending(search.growing() ? "Loading more results" : "Refreshing"));
            else if (ready.notice().isPresent())
                lines.add(failure(ready.notice().get()));
            else if (!search.bulk().marked().isEmpty())
                lines.add(markedStatus(search.bulk().marked()));
            if (ready.items().isEmpty()) lines.add(line("No matches", theme.label()));
            int room = Math.max(1, bodyRows - TILE_ROWS - lines.size());
            int start = windowStart(ready.items().size(), search.cursor(), room);
            List<WorkItem> visible =
                    ready.items().subList(start, Math.min(ready.items().size(), start + room));
            ListFacts facts = ListFacts.of(visible);
            int index = start;
            for (WorkItem item : visible) {
                lines.add(crossRepoRow(
                        item,
                        index == search.cursor(),
                        search.bulk().isMarked(item),
                        item.kind() == WorkItem.Kind.PULL_REQUEST ? "PR    " : "Issue ",
                        facts,
                        inner,
                        now));
                index++;
            }
        } else
            lines.add(
                    search.results() instanceof Items.Loading
                            ? pending("Searching GitHub")
                            : groupNote(search.results()));
        return tile("Issues and pull requests", count, true, lines(lines)).fill();
    }

    /** Rows of the tile that shows the lines around the match under the cursor. */
    private static final int EXCERPT_ROWS = 7;

    /** Rows the results keep at least beside that tile. */
    private static final int EXCERPT_LIST_ROWS = 10;

    /** What GitHub's code search found: each file, then its matching lines, then the lines around the one selected. */
    private Element codeSearch(CodeSearch search, Optional<AppState.OpenRepo.Note> note, int bodyRows, int inner) {
        List<Line> lines = new ArrayList<>();
        ListFilter draft = search.draft();
        lines.add(
                draft.active()
                        ? queryLine(draft, search.query(), CodeSearch.QUALIFIERS, inner)
                        : line("/ Type words of the code", theme.label()));
        note.ifPresent(shown -> lines.add(noteLine(shown)));
        search.failure().ifPresent(message -> lines.add(failure(message)));
        if (search.found().isEmpty()) {
            if (search.query().isEmpty()) {
                lines.add(line("  e.g. HttpClient language:java repo:owner/name", theme.label()));
                lines.add(line("  c searches issues and pull requests instead", theme.label()));
            } else if (search.loading()) {
                lines.add(pending("Searching the code on GitHub"));
            }
            return tile("Code", "", true, lines(lines)).fill();
        }
        CodeMatches found = search.found().get();
        if (search.loading()) {
            lines.add(pending(search.growing() ? "Loading more results" : "Refreshing"));
        }
        if (found.incomplete()) {
            lines.add(warning("GitHub searched only a part: some files may be missing"));
        }
        if (search.rows().isEmpty()) {
            lines.add(line("No matches: GitHub searches default branches only", theme.label()));
        }
        int excerptRows = EXCERPT_ROWS + TILE_ROWS;
        Optional<CodeMatches.Hit> hit = search.selected().flatMap(CodeSearch.Row::hit);
        // The room is kept for every row, so the list does not jump on a file without a matching line
        boolean excerpt = !search.rows().isEmpty() && bodyRows - excerptRows >= EXCERPT_LIST_ROWS;
        int room = Math.max(1, bodyRows - TILE_ROWS - lines.size() - (excerpt ? excerptRows : 0));
        lines.addAll(codeRows(search, room, inner));
        int files = found.files().size();
        String count = (files < found.total() ? files + " of " : "")
                + plural(String.valueOf(Math.max(files, found.total())), "file");
        Element list = tile("Code", count, true, lines(lines)).fill();
        if (!excerpt) {
            return list;
        }
        List<Line> around = hit.map(one -> excerptLines(one, inner))
                .orElseGet(() -> List.of(line("The path matches. Enter opens the file.", theme.label())));
        String path = search.selected().orElseThrow().file().path();
        return column(
                        list,
                        tile(cutStart(path, inner - 2), "", false, lines(around))
                                .length(excerptRows))
                .fill();
    }

    /** The rows that fit in {@code room} around the cursor, each file's name above its matching lines. */
    private List<Line> codeRows(CodeSearch search, int room, int inner) {
        List<CodeSearch.Row> rows = search.rows();
        // Each line on screen: the row it selects, or the file named above row -1 - line
        List<Integer> shown = new ArrayList<>();
        int cursorLine = 0;
        for (int index = 0; index < rows.size(); index++) {
            CodeSearch.Row row = rows.get(index);
            if (row.hit().isPresent() && (index == 0 || rows.get(index - 1).file() != row.file())) {
                shown.add(-1 - index);
            }
            if (index == search.cursor()) {
                cursorLine = shown.size();
            }
            shown.add(index);
        }
        int start = windowStart(shown.size(), cursorLine, room);
        // The first match keeps its file's name in sight
        if (start == cursorLine && start > 0 && room > 1 && shown.get(start - 1) < 0) {
            start--;
        }
        List<Line> lines = new ArrayList<>();
        for (int at : shown.subList(start, Math.min(shown.size(), start + room))) {
            CodeSearch.Row row = rows.get(at < 0 ? -1 - at : at);
            boolean selected = at == search.cursor();
            List<Span> spans = new ArrayList<>(List.of(marker(selected)));
            if (at < 0 || row.hit().isEmpty()) {
                String repo = cut(row.file().repo().fullName(), Math.max(12, inner / 3));
                spans.add(Span.styled(repo + "  ", theme.label()));
                spans.add(Span.styled(cutStart(row.file().path(), inner - 4 - CharWidth.of(repo)), Style.EMPTY.bold()));
            } else {
                CodeMatches.Hit hit = row.hit().get();
                spans.add(Span.raw("  "));
                spans.addAll(matchSpans(hit, inner - 4));
            }
            lines.add(selectable(spans, selected, inner));
        }
        return lines;
    }

    /** The matching line without its indent, from a little before the match when it would be cut off. */
    private List<Span> matchSpans(CodeMatches.Hit hit, int room) {
        String text = hit.line();
        CodeMatches.Range first = hit.ranges().getFirst();
        int from = 0;
        while (from < first.from() && Character.isWhitespace(text.charAt(from))) {
            from++;
        }
        boolean shifted = CharWidth.of(text.substring(from, first.to())) > room;
        if (shifted) {
            from = Math.max(from, first.from() - room / 3);
            if (Character.isLowSurrogate(text.charAt(from))) {
                from++;
            }
        }
        List<Span> spans = new ArrayList<>();
        if (shifted) {
            spans.add(Span.styled("…", theme.label()));
        }
        spans.addAll(highlighted(text, from, hit.ranges(), room - (shifted ? 1 : 0)));
        return spans;
    }

    /** {@code text} from {@code from}, cut to {@code room}, with what matches in bold accent and tabs as a space. */
    private List<Span> highlighted(String text, int from, List<CodeMatches.Range> ranges, int room) {
        List<Span> spans = new ArrayList<>();
        int at = from;
        for (CodeMatches.Range range : ranges) {
            if (range.from() < at) {
                continue;
            }
            spans.add(Span.raw(text.substring(at, range.from()).replace('\t', ' ')));
            spans.add(Span.styled(
                    text.substring(range.from(), range.to()).replace('\t', ' '),
                    Style.EMPTY.fg(theme.accent()).bold()));
            at = range.to();
        }
        spans.add(Span.raw(text.substring(at).replace('\t', ' ')));
        List<Span> fitted = new ArrayList<>();
        int left = room;
        for (Span span : spans) {
            int cells = CharWidth.of(span.content());
            if (left <= 0) {
                break;
            }
            if (cells > 0) {
                fitted.add(cells <= left ? span : Span.styled(cut(span.content(), left), span.style()));
            }
            left -= cells;
        }
        return fitted;
    }

    /** The lines around the match, the matching one marked, without the indent they share. */
    private List<Line> excerptLines(CodeMatches.Hit hit, int inner) {
        List<String> all = hit.lines();
        int start = windowStart(all.size(), hit.row(), EXCERPT_ROWS);
        List<String> visible = all.subList(start, Math.min(all.size(), start + EXCERPT_ROWS));
        int indent = visible.stream()
                .filter(text -> !text.isBlank())
                .mapToInt(text -> text.length() - text.stripLeading().length())
                .min()
                .orElse(0);
        List<Line> lines = new ArrayList<>();
        for (int index = 0; index < visible.size(); index++) {
            String text = visible.get(index);
            boolean matching = start + index == hit.row();
            List<Span> spans = new ArrayList<>(List.of(marker(matching)));
            spans.addAll(
                    highlighted(text, Math.min(indent, text.length()), matching ? hit.ranges() : List.of(), inner - 2));
            lines.add(Line.from(spans));
        }
        return lines;
    }

    /** A path cut at its start: the file's name is at its end. */
    private static String cutStart(String path, int width) {
        return CharWidth.of(path) > width
                ? CharWidth.truncateWithEllipsis(path, Math.max(1, width), CharWidth.TruncatePosition.START)
                : path;
    }

    // Feed

    /** The feed: what was reported, the events, then the one under the cursor in full. */
    private Column feed(Feed feed, int bodyRows, int inner, Instant now) {
        List<Element> parts = new ArrayList<>();
        Line status = feedStatus(feed);
        int free = bodyRows;
        if (!status.isEmpty()) {
            parts.add(cut(Text.from(status)).length(1));
            free -= 1;
        }
        Optional<FeedGroup> selected = feed.selected();
        boolean showDetail = selected.isPresent() && free - DETAIL_ROWS >= 1 + TILE_ROWS;
        int room = Math.max(1, free - (showDetail ? DETAIL_ROWS : 0) - TILE_ROWS);
        List<FeedGroup> rows = feed.rows();
        List<Line> lines = new ArrayList<>();
        ListFilter filter = feed.filter();
        if (filter.active()) {
            lines.add(filterLine(filter.keyword(), filter.typing(), Feed.QUALIFIERS, inner));
            room = Math.max(1, room - 1);
        }
        if (rows.isEmpty()) {
            lines.add(feedEmpty(feed));
            if (feed.source() instanceof FeedSource.PublicProfile
                    && feed.groups().isPresent()
                    && !feed.filtered()) lines.add(line("  " + FEED_END, theme.label()));
        } else {
            int cursor = feed.clampedCursor();
            // The last line is no event: it says the list ends where GitHub stops, and shows with the last event
            int size = rows.size() + 1;
            int start = windowStart(size, cursor == rows.size() - 1 && room > 1 ? cursor + 1 : cursor, room);
            for (int index = start; index < Math.min(size, start + room); index++) {
                lines.add(
                        index == rows.size()
                                ? feedEnd(feed)
                                : feedRow(feed, rows.get(index), index == cursor, inner, now));
            }
        }
        String events = feed.groups().isEmpty()
                ? ""
                : plural((feed.filtered() ? feed.kept() + " of " : "") + feed.events(), "event");
        int freshKept = feed.freshKept();
        String fresh = freshKept == 0 ? "" : " · " + freshKept + " new";
        parts.add(tile(feed.source().label(), events + fresh + (feed.loading() ? " ⋯" : ""), true, lines(lines))
                .fill());
        selected.ifPresent(group -> {
            if (showDetail) {
                parts.add(feedDetail(feed, group, now));
            }
        });
        return column(parts.toArray(Element[]::new)).fill();
    }

    private static final String FEED_END = "GitHub lists nothing older: 300 events at most, from the last 30 days";

    /**
     * The line after the last event. The Events API takes no filter: a keyword that keeps few events says that it only
     * looked at the ones GitHub listed.
     */
    private Line feedEnd(Feed feed) {
        if (feed.few()) {
            return warning("Only " + feed.kept() + " of the " + feed.events()
                    + " events GitHub lists match: it lists none older");
        }
        return line("  " + FEED_END, theme.label());
    }

    private Line feedStatus(Feed feed) {
        if (feed.note().isPresent()) {
            return Line.from(Span.raw(" ")).append(noteLine(feed.note().get()));
        }
        if (feed.signIn()) {
            return Line.from(
                    Span.styled(" ! ", Style.EMPTY.fg(theme.warning()).bold()),
                    Span.raw("Sign in to see your feed: run gh auth login, or set GH_TOKEN, then press r."));
        }
        return feed.failure()
                .map(message -> Line.from(Span.raw(" ")).append(failure(message)))
                .orElse(Line.empty());
    }

    /** What the list shows instead of events. */
    private Line feedEmpty(Feed feed) {
        if (feed.groups().isEmpty()) {
            return feed.loading() || !feed.asked()
                    ? pending("Asking GitHub for " + feedWhose(feed.source()))
                    : line("Not read: r tries again", theme.label());
        }
        if (feed.filtered()) {
            return warning("None of the " + feed.events() + " events GitHub lists match: it lists none older");
        }
        return line("No activity in the last 30 days " + feedFrom(feed.source()) + ".", theme.label());
    }

    private static String feedWhose(FeedSource source) {
        return switch (source) {
            case FeedSource.Received _ -> "the activity you follow";
            case FeedSource.Mine _ -> "your activity";
            case FeedSource.Repository repository ->
                "the activity of " + repository.repo().fullName();
            case FeedSource.PublicProfile p -> "public activity of @" + p.login();
            case FeedSource.Organisation organisation -> "the activity of " + organisation.login();
        };
    }

    private static String feedFrom(FeedSource source) {
        return switch (source) {
            case FeedSource.Received _ -> "from the people and repositories you follow";
            case FeedSource.Mine _ -> "from you";
            case FeedSource.Repository repository -> "in " + repository.repo().fullName();
            case FeedSource.PublicProfile p -> "from @" + p.login();
            case FeedSource.Organisation organisation -> "in " + organisation.login();
        };
    }

    /**
     * Who, what they did and how many times, to what, in which repository, and when. A dot before the actor marks a row
     * with an event new since the user came to the feed.
     */
    private Line feedRow(Feed feed, FeedGroup group, boolean selected, int inner, Instant now) {
        boolean narrow = inner < FEED_NARROW;
        int actorWidth = narrow ? 11 : inner >= WIDE ? 22 : 17;
        int verbWidth = narrow ? 11 : 14;
        int repoWidth = Math.min(28, Math.max(12, inner / 4));
        int aboutWidth = Math.max(1, inner - 2 - actorWidth - verbWidth - repoWidth - AGE_WIDTH);
        FeedEvent event = group.newest();
        int others = group.actors().size() - 1;
        boolean isNew = feed.isNew(group);
        return selectable(
                List.of(
                        marker(selected),
                        Span.styled(
                                isNew ? "● " : "",
                                Style.EMPTY.fg(theme.accent()).bold()),
                        Span.raw(
                                counted(event.actor(), others == 0 ? "" : " +" + others, actorWidth - (isNew ? 2 : 0))),
                        Span.styled(
                                counted(feedVerb(event), group.size() == 1 ? "" : " ×" + group.size(), verbWidth),
                                theme.label()),
                        Span.raw(fit(feed.about(event), aboutWidth - 1) + " "),
                        Span.styled(fit(event.repo().fullName(), repoWidth - 1) + " ", theme.label()),
                        Span.styled(padLeft(age(event.at(), now), AGE_WIDTH), ageStyle(event.at(), now))),
                selected,
                inner);
    }

    /** Under this width inside the tile, the feed's columns shrink so that the subject keeps some room. */
    private static final int FEED_NARROW = 70;

    /** {@code text} cut so that the count after it always shows, in {@code width} cells with a space at the end. */
    private static String counted(String text, String count, int width) {
        int room = Math.max(1, width - 1 - CharWidth.of(count));
        return fit((CharWidth.of(text) > room ? fit(text, room) : text) + count, width - 1) + " ";
    }

    /** The verb in a word the column has room for; the selected tile says it whole. */
    private static String feedVerb(FeedEvent event) {
        return event.verb().equals("requested changes") ? "changes" : event.verb();
    }

    private Element feedDetail(Feed feed, FeedGroup group, Instant now) {
        FeedEvent event = group.newest();
        String about = feed.about(event);
        List<String> actors = group.actors();
        String who = actors.size() <= 3
                ? String.join(", ", actors)
                : String.join(", ", actors.subList(0, 3)) + " and " + (actors.size() - 3) + " more";
        String times = group.size() == 1 ? "" : " " + group.size() + " times since " + ago(group.oldest(), now);
        return fitted(
                "Selected",
                "",
                false,
                List.of(
                        line(about.isEmpty() ? event.repo().fullName() : about, Style.EMPTY.bold()),
                        line(
                                String.join(
                                        " · ",
                                        who + " " + event.verb() + times,
                                        event.repo().fullName(),
                                        ago(event.at(), now)),
                                theme.label()),
                        link(event.url())));
    }

    // Dashboard

    // Pull request

    /**
     * One pull request in three tiles: its title, merge status and reviews, its checks, and its conversation, with the
     * cursor's entry kept in view. The keys are on the status bar; what runs and what the last change reported take
     * one line under the comments, only while there is something to say.
     */
    private Column pullScreen(
            AppState.OpenRepo open,
            PullScreen pull,
            Optional<AuthorCount> count,
            Optional<String> login,
            int bodyRows,
            int inner,
            Instant now) {
        List<Line> summary = new ArrayList<>(pullHead(pull));
        if (pull.head().isPresent()) {
            summary.add(mergeLine(pull.head().get()));
            summary.add(reviewLine(pull));
        }
        List<Line> checks = checkTile(pull, inner);
        String checkNote = refreshing(
                pull,
                PullScreen.Part.CHECKS,
                pull.checks().map(value -> String.valueOf(value.items().size())).orElse(""));
        // A popup over the screen says its own outcome: the line behind it would only peek out
        List<Line> activity = pull.shownPopup().isPresent() ? new ArrayList<>() : activity(pull.running(), pull.note());
        // The checks get their own tile only when the tile and one comment row fit. A short terminal gets one line in
        // the header instead, so the merge status, the most important line, is never pushed off the screen.
        int tiles = TILE_ROWS * 3;
        boolean ownTile = bodyRows - summary.size() - checks.size() - activity.size() - tiles >= 1;
        if (!ownTile) {
            summary.add(pull.checks()
                    .map(this::checkSummary)
                    .orElseGet(() -> pull.failure(PullScreen.Part.CHECKS)
                            .map(message -> warning("Cannot read the checks: " + message))
                            .orElseGet(() -> pending("Asking GitHub for the checks"))));
            checks = List.of();
        }
        // The tiles above the comments, each with its border: the comments keep what is left, and at least one row
        int room = squeezed(summary, activity, bodyRows - checks.size() - (ownTile ? tiles : tiles - TILE_ROWS));
        // The texts of the reviews count as comments, as they read as comments
        int written = pull.conversation().size() - (pull.head().isPresent() ? 1 : 0);
        String commentNote =
                refreshing(pull, PullScreen.Part.COMMENTS, pull.comments().isPresent() ? comments(written) : "");
        List<Element> conversation = conversationTiles(
                pull, pull.comments(), pull.failure(PullScreen.Part.COMMENTS), commentNote, room, inner, open, now);
        List<Element> parts = new ArrayList<>();
        String title = "Pull request";
        String headNote = pull.head()
                .map(head -> authorNote(title, head.author(), WorkItem.Kind.PULL_REQUEST, head.state(), count, inner))
                .orElse("");
        parts.add(fitted(title, refreshing(pull, PullScreen.Part.HEAD, headNote), false, summary));
        if (ownTile) {
            parts.add(fitted("Checks", checkNote, false, checks));
        }
        parts.addAll(conversation);
        if (!activity.isEmpty()) {
            parts.add(activityLines(activity));
        }
        // The tiles keep their own height: what the conversation leaves stays empty
        parts.add(lines(List.of()));
        return column(parts.toArray(Element[]::new)).fill();
    }

    /** The change running now, or what the last one reported. Empty when there is neither. */
    private List<Line> activity(Optional<PullOperation> running, Optional<AppState.OpenRepo.Note> note) {
        List<Line> lines = new ArrayList<>();
        running.ifPresent(operation -> lines.add(pending(operation.progressive() + " …")));
        note.ifPresent(value -> lines.add(noteLine(value)));
        return lines;
    }

    /** The activity under the tiles, indented as the tiles' content is. */
    private static Element activityLines(List<Line> activity) {
        List<Line> indented = activity.stream()
                .map(line -> Line.from(Span.raw(" ")).append(line))
                .toList();
        return cut(Text.from(indented.toArray(Line[]::new))).length(indented.size());
    }

    /** A tile's note, with a mark while GitHub is read again: what shows meanwhile is the previous answer. */
    private static String refreshing(PullScreen pull, PullScreen.Part part, String note) {
        boolean shown = switch (part) {
            case HEAD -> pull.head().isPresent();
            case REVIEWS -> pull.reviews().isPresent();
            case COMMENTS -> pull.comments().isPresent();
            case CHECKS -> pull.checks().isPresent();
            case LINKED -> pull.linked().isPresent();
            case EVENTS -> pull.events().isPresent();
        };
        if (!shown || !pull.loading(part)) {
            return note;
        }
        return note.isEmpty() ? "⋯" : note + " ⋯";
    }

    /** The checks once they arrive, or why they are not there yet. */
    private List<Line> checkTile(PullScreen pull, int inner) {
        if (pull.checks().isPresent()) {
            return checkLines(pull.checks().get(), inner);
        }
        return List.of(pull.failure(PullScreen.Part.CHECKS)
                .map(message -> warning("Cannot read the checks: " + message))
                .orElseGet(() -> pending("Asking GitHub for the checks")));
    }

    /**
     * The width of the state column in the checks popup: 22, or wide enough for the longest state (such as a required
     * check still expected) as long as the names keep {@link #MIN_CHECK_NAME} columns.
     */
    static int checkStateWidth(List<Check> checks, int inner) {
        int longest = checks.stream()
                .mapToInt(check -> check.state().length() + 1 - (check.took().isPresent() ? 0 : 9))
                .max()
                .orElse(0);
        int room = inner - 2 - 2 - 9 - MIN_CHECK_NAME;
        return Math.max(22, Math.min(longest, room));
    }

    private static final int MIN_CHECK_NAME = 16;

    private List<Line> checkLines(PullDetail.Checks checks, int inner) {
        List<Line> lines = new ArrayList<>();
        checks.failure().ifPresent(message -> lines.add(warning("Cannot read the checks: " + message)));
        checks.approval().ifPresent(approval -> lines.add(warning(heldCount(approval) + " · C to approve")));
        if (checks.items().isEmpty()) {
            if (checks.failure().isEmpty() && checks.approval().isEmpty()) {
                lines.add(line("No checks reported for this commit.", theme.label()));
            }
            return lines;
        }
        lines.add(checkCounts(checks));
        int shown = Math.min(checks.items().size(), MAX_CHECK_ROWS);
        for (Check check : checks.items().subList(0, shown)) {
            lines.add(Line.from(
                    Span.styled(checkSymbol(check.outcome()) + " ", checkStyle(check.outcome())),
                    Span.styled(fit(check.name(), Math.max(8, inner - 2)), Style.EMPTY)));
        }
        int more = checks.items().size() - shown;
        if (more > 0) {
            lines.add(line("… " + more + " more · C lists every check", theme.label()));
        }
        return lines;
    }

    private Line checkCounts(PullDetail.Checks checks) {
        return Line.from(countSpans(checks));
    }

    /** The checks in one line of the header, for a terminal too short for the checks tile. */
    private Line checkSummary(PullDetail.Checks checks) {
        if (checks.items().isEmpty() && checks.approval().isEmpty()) {
            return field(
                    "Checks", checks.failure().map(message -> "! " + message).orElse("none reported"));
        }
        List<Span> spans = new ArrayList<>();
        spans.add(Span.styled(pad("Checks", LABEL_WIDTH), theme.label()));
        checks.approval()
                .ifPresent(approval -> spans.add(Span.styled(
                        "! " + heldCount(approval) + "   ",
                        Style.EMPTY.fg(theme.warning()).bold())));
        spans.addAll(countSpans(checks));
        return Line.from(spans);
    }

    /** How many workflow runs GitHub holds for a maintainer, in words. */
    private static String heldCount(RunApproval approval) {
        int count = approval.runs().size();
        return count == 1 ? "1 workflow run awaits approval" : count + " workflow runs await approval";
    }

    /** The runs held for a maintainer, above the checks: each by its workflow, then where its code comes from. */
    private List<Line> heldRuns(RunApproval approval, int inner) {
        List<Line> rows = new ArrayList<>();
        rows.add(warning(heldCount(approval) + ": a approves after a warning"));
        String from = approval.fromFork()
                ? approval.source().isBlank() ? "" : "from " + approval.source()
                : approval.author().isBlank() ? "from this repository" : "by " + approval.author();
        for (WorkflowRun run : approval.runs()) {
            rows.add(Line.from(
                    Span.raw("  "),
                    Span.styled("! ", Style.EMPTY.fg(theme.warning())),
                    Span.raw(fit(run.workflow(), Math.max(8, inner / 2 - 4)) + "  "),
                    Span.styled(fit(from, Math.max(8, inner / 2)), theme.label())));
        }
        return rows;
    }

    /** The warning under the question of an approval, each line with its symbol, the most serious first. */
    private List<Line> approvalCautions(RunApproval approval, boolean diffKey) {
        return RunApprovalText.cautions(approval, diffKey).stream()
                .map(caution -> line(
                        caution.symbol() + " " + caution.text(),
                        switch (caution.level()) {
                            case DANGER -> Style.EMPTY.fg(theme.error()).bold();
                            case WARNING -> Style.EMPTY.fg(theme.warning());
                            case FINE -> Style.EMPTY.fg(theme.success());
                        }))
                .toList();
    }

    private List<Span> countSpans(PullDetail.Checks checks) {
        List<Span> spans = new ArrayList<>();
        for (Check.Outcome outcome : Check.Outcome.values()) {
            long count = checks.count(outcome);
            if (count > 0) {
                spans.add(Span.styled(
                        checkSymbol(outcome) + " " + count + " " + checkWord(outcome) + "   ", checkStyle(outcome)));
            }
        }
        return spans;
    }

    static String checkSymbol(Check.Outcome outcome) {
        return switch (outcome) {
            case FAILING -> "✗";
            case PENDING -> "⋯";
            case PASSING -> "✓";
            case NEUTRAL -> "–";
        };
    }

    private static String checkWord(Check.Outcome outcome) {
        return switch (outcome) {
            case FAILING -> "failing";
            case PENDING -> "pending";
            case PASSING -> "passing";
            case NEUTRAL -> "neutral";
        };
    }

    private Style checkStyle(Check.Outcome outcome) {
        return switch (outcome) {
            case FAILING -> Style.EMPTY.fg(theme.error()).bold();
            case PENDING -> Style.EMPTY.fg(theme.warning()).bold();
            case PASSING -> Style.EMPTY.fg(theme.success());
            case NEUTRAL -> theme.label();
        };
    }

    private List<Line> pullHead(PullScreen pull) {
        if (pull.head().isEmpty()) {
            return List.of(
                    pull.failure().map(this::failure).orElseGet(() -> pending("Asking GitHub for #" + pull.number())));
        }
        PullRequest request = pull.head().get();
        List<Line> lines = new ArrayList<>();
        lines.add(line("#" + request.number() + "  " + request.title(), Style.EMPTY.bold()));
        List<Span> byline = new ArrayList<>(List.of(quiet(request.repo().fullName() + " · by " + request.author())));
        byline.addAll(associationSpans(request.association()));
        byline.addAll(List.of(
                quiet(" · "),
                Span.styled(request.head(), referenceStyle()),
                quiet(" into "),
                Span.styled(request.base(), referenceStyle())));
        lines.add(Line.from(byline));
        request.stack()
                .ifPresent(place -> lines.add(field(
                        "Stack",
                        List.of(quiet("⧉ #" + place.stack() + " · " + place.position() + " of " + place.size()
                                + (place.base().isEmpty() ? "" : " · into " + place.base()))))));
        // Labels only when there are some: a line saying "none" would push the comments down for nothing
        if (!request.labels().isEmpty()) {
            lines.add(field("Labels", labelSpans(request.labels(), request.labelColors())));
        }
        lockLine(request.lock()).ifPresent(lines::add);
        linkedLine("Closes", related(pull.linked(), Linked.Relation.CLOSES), request.repo())
                .ifPresent(lines::add);
        // The same link the list's detail shows, so it can be opened from here too
        lines.add(link(request.url()));
        // A failed refresh keeps the last answer on screen, and says why it is not newer
        pull.failure().ifPresent(message -> lines.add(failure(message)));
        return lines;
    }

    /**
     * The author's association with the repository, as GitHub's badge words it, in brackets so it reads without colour:
     * a first-time contributor stands out in the warning colour, since their pull request needs a closer look.
     */
    private List<Span> associationSpans(Association association) {
        return association
                .label()
                .map(label -> List.of(
                        quiet(" "),
                        Span.styled(
                                "(" + label + ")",
                                association.firstTime() ? Style.EMPTY.fg(theme.warning()) : theme.label())))
                .orElse(List.of());
    }

    /** A locked conversation, with its reason: nothing while anyone may comment, so the comments are not pushed down. */
    Optional<Line> lockLine(Lock lock) {
        if (!lock.locked()) {
            return Optional.empty();
        }
        return Optional.of(Line.from(
                Span.styled(pad("Locked", LABEL_WIDTH), theme.label()),
                Span.styled(
                        lock.reason().map(LockReason::apiValue).orElse("without a reason"),
                        Style.EMPTY.fg(theme.warning()))));
    }

    /**
     * The linked pull requests or issues, each with its state symbol: one shows its title too. Nothing while GitHub is
     * asked or when there is none, so the comments are not pushed down for it; J says why.
     */
    private Optional<Line> linkedLine(String label, Optional<List<Linked>> linked, RepoRef from) {
        List<Linked> items = linked.orElse(List.of());
        if (items.isEmpty()) {
            return Optional.empty();
        }
        List<Span> spans = new ArrayList<>();
        spans.add(Span.styled(pad(label, LABEL_WIDTH), theme.label()));
        for (Linked item : items) {
            if (spans.size() > 1) {
                spans.add(Span.raw("  "));
            }
            spans.add(Span.styled(linkedIcon(item), linkedStyle(item)));
            spans.add(Span.styled(item.reference(from), referenceStyle()));
        }
        if (items.size() == 1) {
            spans.add(Span.raw(" " + items.getFirst().title()));
        }
        return Optional.of(Line.from(spans));
    }

    private static Optional<List<Linked>> related(Optional<List<Linked>> linked, Linked.Relation relation) {
        return linked.map(items ->
                items.stream().filter(item -> item.relation() == relation).toList());
    }

    /** The sub-issues with how many are closed, then each with its state symbol: GitHub's progress at a glance. */
    private Optional<Line> subIssuesLine(Optional<List<Linked>> linked, RepoRef from) {
        List<Linked> items = linked.orElse(List.of());
        if (items.isEmpty()) {
            return Optional.empty();
        }
        long done = items.stream()
                .filter(item -> item.state() != WorkItem.State.OPEN)
                .count();
        List<Span> spans = new ArrayList<>();
        spans.add(Span.styled("Sub-issues ", theme.label()));
        spans.add(Span.styled(
                done + "/" + items.size() + " done",
                done == items.size() ? Style.EMPTY.fg(theme.success()) : Style.EMPTY));
        for (Linked item : items) {
            spans.add(Span.raw("  "));
            spans.add(Span.styled(linkedIcon(item), linkedStyle(item)));
            spans.add(Span.styled(item.reference(from), referenceStyle()));
        }
        return Optional.of(Line.from(spans));
    }

    private static final String COMMIT_ICON = "─" + CommitGraph.COMMIT + "─ ";

    private Line linkRow(TextLinks.Row row, RepoRef open, boolean selected, int inner, int relationWidth) {
        String prefix = pad(row.destination().map(AppView::destinationLabel).orElse(" @  mentions"), 4 + relationWidth);
        int room = Math.max(1, inner - 2 - CharWidth.of(prefix));
        String label = row.label(open);
        if (CharWidth.of(label) > room) {
            label = CharWidth.truncateWithEllipsis(label, room, CharWidth.TruncatePosition.START);
        }
        return selectable(
                List.of(marker(selected), Span.styled(prefix, theme.label()), Span.styled(label, referenceStyle())),
                selected,
                inner);
    }

    private static String destinationLabel(TextLinks.Destination target) {
        if (target.runId() > 0) return " ▶  run";
        if (target.file().isPresent()) return " ▤  file";
        if (target.sha().isPresent()) return COMMIT_ICON + "commit";
        if (target.discussion() > 0) return " ≡  discussion";
        return " ▣  repository";
    }

    private static String pickerIcon(Linked item) {
        String kind = switch (item.kind()) {
            case ISSUE -> "● ";
            case PULL_REQUEST -> "⎇ ";
            case DISCUSSION -> "≡ ";
        };
        return switch (item.state()) {
            case OPEN -> " " + kind;
            case CLOSED -> "✓" + kind;
            case MERGED -> "◆" + kind;
        };
    }

    /** The state as a symbol, as the lists show it, so it reads without colour too. */
    private static String linkedIcon(Linked item) {
        if (item.kind() == WorkItem.Kind.DISCUSSION)
            return item.state() == WorkItem.State.CLOSED ? "✓ discussion " : "discussion ";
        return switch (item.state()) {
            case MERGED -> "◆ ";
            case CLOSED -> "✓ ";
            case OPEN -> "● ";
        };
    }

    private Style linkedStyle(Linked item) {
        return switch (item.state()) {
            case MERGED -> Style.EMPTY.fg(theme.merged());
            case OPEN -> Style.EMPTY.fg(theme.success());
            case CLOSED -> theme.label();
        };
    }

    /** The merge status: it reads the pull request alone, so it shows before the reviews and checks arrive. */
    private Line mergeLine(PullRequest request) {
        PullPlan.Status status =
                PullPlan.status(new PullDetail(request, List.of(), List.of(), PullDetail.Checks.none()));
        return Line.from(
                Span.styled(pad("Merge", LABEL_WIDTH), theme.label()),
                Span.styled(status.symbol() + " " + status.text(), toneStyle(status.tone())));
    }

    /** Who approved, who asked for changes and who is asked to review, once the reviews arrive. */
    private Line reviewLine(PullScreen pull) {
        if (pull.reviews().isEmpty()) {
            return pull.failure(PullScreen.Part.REVIEWS)
                    .map(message -> field("Reviews", "cannot read them: " + message))
                    .orElseGet(() -> Line.from(
                            Span.styled(pad("Reviews", LABEL_WIDTH), theme.label()),
                            Span.styled("⋯ asking GitHub", theme.label())));
        }
        PullDetail.ReviewSummary reviews = pull.detail().orElseThrow().reviewSummary();
        // The words say it without colour; green approvals and yellow change requests read at a glance
        List<Span> parts = new ArrayList<>();
        if (!reviews.approvedBy().isEmpty()) {
            parts.add(Span.styled(
                    "✓ approved by " + String.join(", ", reviews.approvedBy()), toneStyle(PullPlan.Tone.SUCCESS)));
        }
        if (!reviews.changesRequestedBy().isEmpty()) {
            if (!parts.isEmpty()) {
                parts.add(Span.raw("   "));
            }
            parts.add(Span.styled(
                    "✗ changes requested by " + String.join(", ", reviews.changesRequestedBy()),
                    toneStyle(PullPlan.Tone.WARNING)));
        }
        List<String> requested = pull.head().map(PullRequest::reviewRequests).orElse(List.of());
        if (!requested.isEmpty()) {
            if (!parts.isEmpty()) {
                parts.add(Span.raw("   "));
            }
            parts.add(Span.styled("○ requested from " + String.join(", ", requested), theme.label()));
        }
        if (parts.isEmpty()) {
            parts.add(Span.raw("none yet"));
        }
        if (pull.loading(PullScreen.Part.REVIEWS)) {
            parts.add(Span.raw("  ⋯"));
        }
        return field("Reviews", parts);
    }

    private Style toneStyle(PullPlan.Tone tone) {
        return switch (tone) {
            case SUCCESS -> Style.EMPTY.fg(theme.success()).bold();
            case WARNING -> Style.EMPTY.fg(theme.warning()).bold();
            case ERROR -> Style.EMPTY.fg(theme.error()).bold();
            case MERGED -> Style.EMPTY.fg(theme.merged()).bold();
            case MUTED -> theme.label();
        };
    }

    private static List<KeyMap.Hint> pullHints(PullScreen pull, Optional<String> login, boolean session) {
        if (pull.proposed().isPresent()) {
            return KeyMap.CONFIRM_HINTS;
        }
        // While a change runs, the keys that propose another one are refused: the bar does not offer them
        boolean idle = pull.running().isEmpty();
        Optional<PullDetail> detail = pull.detail();
        KeyMap.Offers offers = !idle
                ? KeyMap.Offers.NONE
                : new KeyMap.Offers(
                        PullPlan.refusal(detail, PullOperation.APPROVE, login).isEmpty(),
                        PullPlan.mergeOffer(detail),
                        PullPlan.refusal(detail, PullOperation.CLOSE).isEmpty(),
                        PullPlan.refusal(detail, PullOperation.ASSIGN, login).isEmpty(),
                        PullPlan.refusal(detail, PullOperation.UNASSIGN, login).isEmpty(),
                        PullPlan.decidedBy(detail, login),
                        PullPlan.refusal(detail, PullOperation.REOPEN).isEmpty(),
                        Optional.empty(),
                        PullPlan.refusal(detail, PullOperation.REVERT).isEmpty());
        return linkedHints(
                pull,
                session,
                KeyMap.withReviewers(
                        KeyMap.pullHints(
                                offers,
                                pull.fromDashboard(),
                                !pull.conversation().isEmpty(),
                                idle && pull.head().isPresent(),
                                idle && replyable(pull),
                                idle && manageable(pull),
                                idle
                                        && pull.reviews().isPresent()
                                        && PullPlan.refusal(detail, PullOperation.COPILOT_REVIEW)
                                                .isEmpty(),
                                Optional.of(PullPlan.draftToggle(detail))
                                        .filter(operation -> idle
                                                && PullPlan.refusal(detail, operation)
                                                        .isEmpty()),
                                idle && PullPlan.updateOffer(detail),
                                idle && PullPlan.deleteBranchOffer(detail)),
                        idle
                                && PullPlan.refusal(detail, PullOperation.REQUEST_REVIEWS)
                                        .isEmpty()));
    }

    /**
     * J where the screen has linked items or an agent {@code session}, and Esc naming the one J came from. z locks or unlocks the conversation, and W
     * subscribes or unsubscribes, once GitHub said which applies.
     */
    private static List<KeyMap.Hint> linkedHints(DetailScreen detail, boolean session, List<KeyMap.Hint> hints) {
        boolean idle = detail.running().isEmpty();
        boolean linked = idle
                && (session
                        || detail.conversation().stream().anyMatch(c -> c.body().contains("@"))
                        || !detail.branches().isEmpty()
                        || detail.reachable().filter(items -> !items.isEmpty()).isPresent());
        Optional<PullOperation> lock = lockOffer(detail);
        Optional<PullOperation> subscription =
                idle ? detail.subscription().map(PullPlan::subscriptionToggle) : Optional.empty();
        boolean stacked = idle
                && detail instanceof PullScreen pull
                && pull.head().flatMap(PullRequest::stack).isPresent();
        List<Comment> rows = detail.conversation();
        boolean author = idle
                && !rows.isEmpty()
                && ProfileModel.profiled(rows.get(detail.clampedCursor()).author());
        List<KeyMap.Hint> shown = KeyMap.withStack(
                KeyMap.withLinked(
                        KeyMap.withSubscription(KeyMap.withLock(hints, lock, onDescription(detail)), subscription),
                        linked,
                        detail.back()
                                .map(AppView::backName)
                                .or(() -> detail.left().flatMap(AppView::leftName))),
                stacked);
        return KeyMap.withAuthor(shown, author);
    }

    private static boolean onSession(AppState state, DetailScreen detail) {
        return !state.agents().sessions(state.open().repo(), detail).isEmpty()
                || !state.agents()
                        .cloudTasks(
                                new ItemRef(state.open().repo(), detail.number()),
                                detail.linked().orElse(List.of()))
                        .isEmpty();
    }

    /** Esc on an item opened from an agent's conversation goes back there, once no other item is left behind it. */
    private static List<KeyMap.Hint> withAnswerBack(List<KeyMap.Hint> hints, RepoWork work) {
        boolean last = work.detail()
                .filter(detail -> detail.back().isEmpty() && detail.left().isEmpty())
                .isPresent();
        return last && work.conversation().isPresent()
                ? KeyMap.withLinked(hints, false, Optional.of("the answer"))
                : hints;
    }

    /** What Esc goes back to from an item J, the stack popup or [ ] opened: the stack when its popup waits there. */
    private static String backName(DetailScreen back) {
        if (back instanceof PullScreen pull
                && pull.popup().filter(PullPopup.Stack.class::isInstance).isPresent()) {
            return pull.head()
                    .flatMap(PullRequest::stack)
                    .map(place -> "stack #" + place.stack())
                    .orElse("the stack");
        }
        return "#" + back.number();
    }

    /**
     * What Esc goes back to from an item a reference opened: the pull request or issue it was read in, or the release,
     * the alert, the file or the README.
     */
    private static Optional<String> leftName(AppState.OpenRepo left) {
        Optional<DetailScreen> item = left.work().detail();
        if (item.isPresent()) {
            return Optional.of(left.repo().fullName() + "#" + item.get().number());
        }
        return switch (left.work().popup().orElse(null)) {
            case RepoPopup.ReleasePage page -> Optional.of(page.release().tag());
            case SecurityPopup security ->
                security.page().map(page -> page.alert().reference());
            case RepoPopup.File file ->
                Optional.of(file.path().substring(file.path().lastIndexOf('/') + 1));
            case null ->
                left.work().readme().focused()
                        ? left.work().readme().readme().map(ContentClient.Readme::path)
                        : Optional.empty();
            default -> Optional.empty();
        };
    }

    // Issue

    /**
     * One issue in two tiles: its title, state and facts, and its conversation, with the cursor's entry kept in
     * view. What runs and what the last change reported take one line under them.
     */
    private Column issueScreen(
            AppState.OpenRepo open,
            IssueScreen issue,
            Optional<AuthorCount> count,
            Optional<String> login,
            int bodyRows,
            int inner,
            Instant now) {
        List<Line> summary = new ArrayList<>(issueHead(issue, now));
        List<Line> activity =
                issue.shownPopup().isPresent() ? new ArrayList<>() : activity(issue.running(), issue.note());
        int room = squeezed(summary, activity, bodyRows - TILE_ROWS * 2);
        String written = issue.comments().map(list -> comments(list.size())).orElse("");
        String commentNote =
                issue.comments().isPresent() && issue.loading(IssueScreen.Part.COMMENTS) ? written + " ⋯" : written;
        String title = "Issue";
        String author = issue.head()
                .map(head -> authorNote(title, head.author(), WorkItem.Kind.ISSUE, head.state(), count, inner))
                .orElse("");
        String headNote =
                issue.head().isPresent() && issue.loading(IssueScreen.Part.HEAD) ? (author + " ⋯").strip() : author;
        List<Element> parts = new ArrayList<>();
        parts.add(fitted(title, headNote, false, summary));
        parts.addAll(conversationTiles(
                issue,
                issue.comments(),
                issue.failure(IssueScreen.Part.COMMENTS),
                commentNote,
                room,
                inner,
                open,
                now));
        if (!activity.isEmpty()) {
            parts.add(activityLines(activity));
        }
        // The tiles keep their own height: what the conversation leaves stays empty
        parts.add(lines(List.of()));
        return column(parts.toArray(Element[]::new)).fill();
    }

    /**
     * The rows left for the comments once the tiles above take {@code summary} and the activity line takes {@code
     * next}. On a short terminal, lines go from the end of the activity, then of the summary, each keeping its first
     * line, so the description and the cursor's row stay on screen.
     */
    static int squeezed(List<Line> summary, List<Line> next, int available) {
        while (available - summary.size() - next.size() < 1 && next.size() > 1) {
            next.removeLast();
        }
        while (available - summary.size() - next.size() < 1 && summary.size() > 1) {
            summary.removeLast();
        }
        return Math.max(1, available - summary.size() - next.size());
    }

    /**
     * An entry of the conversation shows this many lines of its text at most: Enter reads the rest. The description
     * takes more when the conversation leaves rows of the tile free.
     */
    static final int ENTRY_ROWS = 6;

    /** From this many rows, a blank line parts the entries and another parts a heading from its text. */
    static final int AIRY_ROWS = 6;

    /**
     * The whole conversation in one tile, as GitHub shows it: the description, then the comments newest first, each
     * under a heading with its author, age and state, its text laid out as the reader lays it out. The tile is as tall as the conversation; the
     * rows it would leave free go to a long description first. A longer conversation scrolls, keeping the cursor's
     * entry whole and near the middle.
     */
    private List<Element> conversationTiles(
            DetailScreen detail,
            Optional<List<Comment>> comments,
            Optional<String> failure,
            String note,
            int room,
            int inner,
            AppState.OpenRepo open,
            Instant now) {
        List<Comment> conversation = detail.conversation();
        CommentText.Links links = open.textLinks();
        TextSearch search = open.work().textSearch();
        String place = TextSearch.conversationPlace(open.repo(), detail.number());
        int cursor = detail.clampedCursor();
        // A short terminal drops the blank lines first, so the text of the cursor's entry keeps its rows
        boolean airy = room >= AIRY_ROWS;
        int bodyLimit = Math.min(ENTRY_ROWS, room - (airy ? 2 : 1));
        int rows = Math.max(1, room);
        // Each entry takes a line at least, so one further than the tile's height from the cursor's cannot show: the
        // lines laid out are a slice of the whole conversation's, and the window over them is the same
        int first = Math.max(0, cursor - rows);
        int last = Math.min(conversation.size(), cursor + rows + 1);
        Layout layout = conversationLayout(
                detail, search, place, comments, failure, first, last, cursor, bodyLimit, bodyLimit, airy, inner, links,
                now);
        // A conversation that leaves rows free gives them to the description, so a long one is read without Enter. A
        // busy conversation keeps the cap, as the cursor's entry must stay whole and in view. The description waits
        // for the comments, so it does not grow and then shrink back when they arrive.
        int spare = rows - layout.lines().size();
        boolean settled = comments.isPresent() || failure.isPresent();
        if (spare > 0 && settled && first == 0 && !conversation.isEmpty() && detail.isDescription(0) && bodyLimit > 0) {
            layout = conversationLayout(
                    detail,
                    search,
                    place,
                    comments,
                    failure,
                    first,
                    last,
                    cursor,
                    bodyLimit + spare,
                    bodyLimit,
                    airy,
                    inner,
                    links,
                    now);
        }
        List<Line> lines = layout.lines();
        List<Line> shown =
                lines.size() <= rows ? lines : entryWindow(lines, layout.heads(), layout.start(), layout.end(), rows);
        String tileNote =
                searchNote(search, place, () -> TextSearch.sources(detail, inner), links, cursor, note, inner);
        return List.of(fitted("Conversation", tileNote, true, shown));
    }

    /** The lines of a conversation's slice, where each entry begins, and the rows of the cursor's entry. */
    private record Layout(List<Line> lines, List<Integer> heads, int start, int end) {}

    /**
     * The entries from {@code first} to {@code last} with the line under them, the description showing at most {@code
     * descriptionLimit} lines of its text and each comment {@code commentLimit}.
     */
    private Layout conversationLayout(
            DetailScreen detail,
            TextSearch search,
            String place,
            Optional<List<Comment>> comments,
            Optional<String> failure,
            int first,
            int last,
            int cursor,
            int descriptionLimit,
            int commentLimit,
            boolean airy,
            int inner,
            CommentText.Links links,
            Instant now) {
        List<Comment> conversation = detail.conversation();
        List<Line> lines = new ArrayList<>();
        if (first == 0) {
            failure.ifPresent(message -> lines.add(warning("Cannot read the comments: " + message)));
            detail.eventsFailure().ifPresent(message -> lines.add(warning("Cannot read the timeline: " + message)));
        }
        int start = 0;
        int end = lines.size();
        List<Integer> heads = new ArrayList<>();
        // The events wait for the comments, so they do not show in one place and then move between them
        boolean timeline = comments.isPresent();
        for (int index = first; index < last; index++) {
            if (airy && index > 0) {
                lines.add(Line.from(Span.raw("")));
            }
            if (timeline) {
                List<TimelineEvent> events = TimelineText.above(detail, conversation, index);
                events.forEach(event -> {
                    heads.add(lines.size());
                    lines.add(eventLine(event, inner, now));
                });
                if (airy && !events.isEmpty()) {
                    lines.add(Line.from(Span.raw("")));
                }
            }
            heads.add(lines.size());
            boolean selected = index == cursor;
            if (selected) {
                start = lines.size();
            }
            boolean description = detail.isDescription(index);
            lines.addAll(entryLines(
                    conversation.get(index),
                    description,
                    List.of(),
                    search.marks(place, TextSearch.key(conversation.get(index))),
                    selected,
                    inner,
                    description ? descriptionLimit : commentLimit,
                    airy,
                    links,
                    now));
            if (selected) {
                end = lines.size();
            }
        }
        Optional<Line> after = Optional.empty();
        if (comments.isEmpty()) {
            if (failure.isEmpty()) {
                after = Optional.of(pending("Asking GitHub for the comments"));
            }
        } else if (comments.get().isEmpty()) {
            after = Optional.of(line("No comments yet.", theme.label()));
        }
        if (last == conversation.size() && timeline) {
            List<TimelineEvent> events = TimelineText.below(detail, conversation);
            if (airy && !events.isEmpty() && !conversation.isEmpty()) {
                lines.add(Line.from(Span.raw("")));
            }
            events.forEach(event -> {
                heads.add(lines.size());
                lines.add(eventLine(event, inner, now));
            });
        }
        if (last == conversation.size()) {
            after.ifPresent(value -> {
                if (airy && !conversation.isEmpty()) {
                    lines.add(Line.from(Span.raw("")));
                }
                lines.add(value);
            });
        }
        return new Layout(lines, heads, start, end);
    }

    private static String comments(int count) {
        return plural(String.valueOf(count), "comment");
    }

    /**
     * One event between the comments, on a line of its own under the entries' headings: its sign, who did it, what they
     * did and when. What they did is cut first, so the age always shows.
     */
    private Line eventLine(TimelineEvent event, int inner, Instant now) {
        List<Span> spans =
                new ArrayList<>(List.of(Span.raw("  "), quiet(event.kind().sign() + " ")));
        spans.add(Span.styled(event.actor(), referenceStyle()));
        String age = " · " + ago(event.at(), now);
        int room = inner - Line.from(spans).width() - CharWidth.of(age) - 1;
        String words = " " + event.words();
        if (CharWidth.of(words) > room) {
            words = room <= 1 ? "" : CharWidth.truncateWithEllipsis(words, room, CharWidth.TruncatePosition.END);
        }
        spans.add(quiet(words));
        spans.add(quiet(age));
        return Line.from(spans);
    }

    /** Why trusting a folder is a risk: its own config runs programs as the user, on fetch, status, commit and push. */
    static final String TRUST_WARNING =
            "Git then runs what that config names, as you. Trust only a folder you made or got from someone you trust.";

    /** The sign before Copilot's name. */
    static final String COPILOT_SIGN = "✦";

    /** The sign before a bot's name. */
    static final String BOT_SIGN = "⚙";

    /**
     * The author of an entry in the reference colour, with a sign before Copilot or a bot, whose {@code [bot]} suffix
     * the sign replaces. A hidden comment's author stays muted, as its text is folded.
     */
    private List<Span> authorSpans(String login, boolean hidden) {
        String lower = login.toLowerCase(Locale.ROOT);
        boolean bot = lower.endsWith("[bot]");
        String name = bot ? login.substring(0, login.length() - "[bot]".length()) : login;
        Optional<String> sign = lower.startsWith("copilot")
                ? Optional.of(COPILOT_SIGN)
                : bot ? Optional.of(BOT_SIGN) : Optional.empty();
        Style style = hidden ? theme.label() : referenceStyle().bold();
        List<Span> spans = new ArrayList<>();
        sign.ifPresent(value -> spans.add(Span.styled(value + " ", theme.label())));
        spans.add(Span.styled(name, style));
        return spans;
    }

    /**
     * The slice of {@code lines} that holds the entry from {@code start} to {@code end} whole, near the middle. It
     * begins on one of the {@code heads} where it can, so no entry shows without its author.
     */
    static List<Line> entryWindow(List<Line> lines, List<Integer> heads, int start, int end, int room) {
        int top = start - Math.max(0, room - (end - start)) / 2;
        top = Math.max(top, end - room);
        top = Clamp.to(top, Math.min(start, lines.size() - room));
        int from = top;
        int earlier = heads.stream()
                .filter(head -> head <= from && end - head <= room)
                .reduce((first, second) -> second)
                .orElse(-1);
        int later = heads.stream()
                .filter(head -> head >= from && head <= start)
                .findFirst()
                .orElse(top);
        top = earlier >= 0 ? earlier : later;
        return lines.subList(top, Math.min(lines.size(), top + room));
    }

    /**
     * One entry: a heading ruled to the edge with the author, the age and what sets the entry apart, then its first lines behind a
     * gutter that wears the accent under the cursor. A hidden comment shows only its heading, as GitHub folds it.
     *
     * @param marks after the age in the heading: what sets an entry of a discussion apart
     * @param search the matches to mark; an entry cut short shows the lines around the current one
     */
    List<Line> entryLines(
            Comment comment,
            boolean description,
            List<Span> marks,
            TextSearch.Marks search,
            boolean selected,
            int inner,
            int limit,
            boolean airy,
            CommentText.Links links,
            Instant now) {
        boolean hidden = !description && comment.moderation().hidden();
        List<Span> heading = new ArrayList<>(List.of(marker(selected)));
        heading.addAll(authorSpans(comment.author(), hidden));
        List<String> facts = new ArrayList<>();
        if (description) {
            // A pull request's description carries no date of its own: its age is the pull request's
            if (!comment.createdAt().equals(Instant.EPOCH)) {
                facts.add("opened " + ago(comment.createdAt(), now));
            }
        } else {
            facts.add(ago(comment.createdAt(), now));
            if (comment.inline()) {
                facts.add("on the diff");
            }
            if (hidden) {
                facts.add(comment.moderation().hiddenWords());
            }
        }
        if (!facts.isEmpty()) {
            heading.add(Span.styled(" · " + String.join(" · ", facts), theme.label()));
        }
        if (description) {
            heading.add(Span.styled(" · description", Style.EMPTY.fg(theme.accent())));
        }
        heading.addAll(marks);
        // The heading runs as a rule to the edge, so each entry stands apart
        int rule = inner - Line.from(heading).width() - 1;
        if (rule > 0) {
            heading.add(
                    Span.styled(" " + "─".repeat(rule), Style.EMPTY.fg(selected ? theme.accent() : theme.border())));
        }
        List<Line> lines = new ArrayList<>();
        lines.add(selectable(heading, selected, inner));
        if (hidden || limit <= 0) {
            return lines;
        }
        int width = entryTextWidth(inner);
        List<CommentText.Row> rows = new ArrayList<>(
                comment.body().isBlank() ? List.of() : CommentText.layout(comment.body(), width, links));
        while (!rows.isEmpty() && rows.getFirst().text().isBlank()) {
            rows.removeFirst();
        }
        while (!rows.isEmpty() && rows.getLast().text().isBlank()) {
            rows.removeLast();
        }
        Span gutter = Span.styled("  │ ", Style.EMPTY.fg(selected ? theme.accent() : theme.border()));
        if (airy) {
            lines.add(Line.from(gutter));
        }
        if (rows.isEmpty()) {
            lines.add(Line.from(gutter, Span.styled(description ? "(no description)" : "(no text)", theme.label())));
            reactionLine(comment.reactions(), width).ifPresent(spans -> lines.add(withGutter(gutter, spans)));
            return lines;
        }
        boolean cut = rows.size() > limit;
        Map<Integer, List<TextSearch.Piece>> found = TextSearch.marked(rows, search);
        EntryRows shown = EntryRows.of(rows.size(), limit, matchRow(found));
        if (shown.above()) {
            lines.add(Line.from(gutter, Span.styled("… " + lineCount(shown.start(), "earlier"), theme.label())));
        }
        for (int index = shown.start(); index < shown.end(); index++) {
            CommentText.Row row = rows.get(index);
            String text = cut && limit == 1 ? fit(row.text() + " …", width) : row.text();
            lines.add(withGutter(gutter, found(rowSpans(row, text), found.get(index))));
        }
        if (shown.below()) {
            lines.add(Line.from(
                    gutter, Span.styled("… " + lineCount(rows.size() - shown.end(), "more"), theme.label())));
        }
        reactionLine(comment.reactions(), width).ifPresent(spans -> lines.add(withGutter(gutter, spans)));
        return lines;
    }

    private static String lineCount(int count, String which) {
        return count + " " + which + " line" + (count == 1 ? "" : "s");
    }

    /** The columns of an entry's text in a conversation tile {@code inner} wide, behind its gutter. */
    static int entryTextWidth(int inner) {
        return Math.max(10, inner - 4);
    }

    /** The row the current match begins on, or -1 when the text holds none. */
    private static int matchRow(Map<Integer, List<TextSearch.Piece>> found) {
        return found.values().stream()
                .flatMap(List::stream)
                .filter(TextSearch.Piece::current)
                .mapToInt(TextSearch.Piece::row)
                .min()
                .orElse(-1);
    }

    /**
     * The rows of an entry's text that show, from {@code start} to before {@code end}, and whether a line above or below
     * them counts the others.
     */
    record EntryRows(int start, int end, boolean above, boolean below) {

        /** The first of {@code size} rows in {@code limit} lines, or those around {@code row} when it is not among them. */
        static EntryRows of(int size, int limit, int row) {
            if (size <= limit) {
                return new EntryRows(0, size, false, false);
            }
            if (limit == 1) {
                int only = Math.max(0, row);
                return new EntryRows(only, only + 1, false, false);
            }
            if (row < limit - 1) {
                return new EntryRows(0, limit - 1, false, true);
            }
            if (row >= size - (limit - 1)) {
                return new EntryRows(size - (limit - 1), size, true, false);
            }
            if (limit == 2) {
                return new EntryRows(row, row + 1, false, true);
            }
            int start = row - (limit - 2) / 2;
            return new EntryRows(start, start + limit - 2, true, true);
        }
    }

    /**
     * {@code spans} with the matches of a search drawn over them: bold and underlined, the current one reversed, so they
     * stand apart without colour.
     */
    List<Span> found(List<Span> spans, List<TextSearch.Piece> pieces) {
        if (pieces == null || pieces.isEmpty()) {
            return spans;
        }
        List<Span> marked = new ArrayList<>();
        int offset = 0;
        for (Span span : spans) {
            String content = span.content();
            int at = 0;
            for (TextSearch.Piece piece : pieces) {
                int start = Clamp.to(piece.start() - offset, content.length());
                int end = Clamp.to(piece.end() - offset, content.length());
                if (end <= start) {
                    continue;
                }
                if (start > at) {
                    marked.add(Span.styled(content.substring(at, start), span.style()));
                }
                Style match = Style.EMPTY.fg(theme.warning()).bold();
                marked.add(Span.styled(
                        content.substring(start, end),
                        span.style().patch(piece.current() ? match.reversed() : match.underlined())));
                at = end;
            }
            if (at < content.length()) {
                marked.add(Span.styled(content.substring(at), span.style()));
            }
            offset += content.length();
        }
        return marked;
    }

    /** The note of a conversation's tile: the search and where it is, or {@code note} without one. */
    String searchNote(
            TextSearch search,
            String place,
            Supplier<List<TextSearch.Source>> sources,
            CommentText.Links links,
            int cursor,
            String note,
            int inner) {
        if (!search.active() || !search.place().equals(place)) {
            return note;
        }
        String position = search.keyword().isBlank() ? "" : " " + search.position(sources.get(), links, cursor);
        // The title and the borders of the tile keep their columns
        return searchKeyword(search, inner - CharWidth.of(position) - 20) + position;
    }

    /** The keyword as it is typed, its end kept when it is longer than {@code room}. */
    private String searchKeyword(TextSearch search, int room) {
        int columns = Math.max(8, room);
        return "/ "
                + (search.typing()
                        ? typedText(search.keyword(), true, columns)
                        : CharWidth.truncateWithEllipsis(search.keyword(), columns, CharWidth.TruncatePosition.START));
    }

    Optional<Line> searchLine(TextSearch search, String place, List<CommentText.Row> rows, int room) {
        return searchLine(search, place, "", rows, room);
    }

    /** The last line of a popup while its text is searched, in place of its keys: the keyword, the position, the keys. */
    private Optional<Line> searchLine(
            TextSearch search, String place, String key, List<CommentText.Row> rows, int room) {
        if (!search.active() || !search.place().equals(place)) {
            return Optional.empty();
        }
        int count = TextSearch.matches(rows, search.keyword()).size();
        int current = search.entry().equals(key) && search.match() < count ? search.match() : -1;
        String position = search.keyword().isBlank() ? "" : "  " + TextSearch.position(current, count);
        String keys = search.typing()
                ? "  enter done · esc clear"
                : "  n next · N previous" + (search.inReader() || key.isEmpty() ? " · esc clear" : " · esc close");
        String keyword = searchKeyword(search, room - CharWidth.of(position + keys) - 4);
        return Optional.of(Line.from(
                Span.styled(" " + keyword, Style.EMPTY.fg(theme.accent()).bold()),
                Span.raw(position),
                Span.styled(keys, theme.label())));
    }

    /** A popup's line of keys with the search before Esc, where {@code room} has the columns for it. */
    static String withFind(String keys, int room) {
        int escape = keys.lastIndexOf(" · esc ");
        String find = " · / find";
        return escape < 0 || CharWidth.of(keys + find) > room
                ? keys
                : keys.substring(0, escape) + find + keys.substring(escape);
    }

    static Line indented(List<Span> spans) {
        return withGutter(Span.raw(" "), spans);
    }

    private static Line withGutter(Span gutter, List<Span> spans) {
        List<Span> all = new ArrayList<>(List.of(gutter));
        all.addAll(spans);
        return Line.from(all);
    }

    /**
     * The reactions under an entry, as GitHub shows them: each emoji with its count, the user's own in the accent and
     * bold. Those that do not fit in {@code width} are left out. Empty when nobody reacted.
     */
    private Optional<List<Span>> reactionLine(ReactionTally tally, int width) {
        if (tally.isEmpty()) {
            return Optional.empty();
        }
        List<Span> spans = new ArrayList<>();
        int used = 0;
        for (Reaction reaction : Reaction.values()) {
            int count = tally.count(reaction);
            if (count == 0) {
                continue;
            }
            String chip = reaction.emoji() + " " + count;
            int chipWidth = CharWidth.of(chip);
            int gap = spans.isEmpty() ? 0 : 2;
            if (used + gap + chipWidth > width) {
                break;
            }
            if (gap > 0) {
                spans.add(Span.raw("  "));
            }
            boolean mine = tally.mine().contains(reaction);
            spans.add(Span.styled(chip, mine ? Style.EMPTY.fg(theme.accent()).bold() : theme.label()));
            used += gap + chipWidth;
        }
        return spans.isEmpty() ? Optional.empty() : Optional.of(spans);
    }

    private Style rowStyle(CommentText.Kind kind) {
        return switch (kind) {
            case HEADING -> Style.EMPTY.bold().fg(theme.accent());
            case CODE -> theme.label();
            case CODE_LABEL -> theme.label().italic();
            case QUOTE -> Style.EMPTY.italic();
            case SUMMARY, TABLE_HEAD -> Style.EMPTY.bold();
            case TEXT, ALERT_TITLE, ALERT, TABLE -> Style.EMPTY;
        };
    }

    /**
     * A row of laid out Markdown, as spans. An alert's bar and label take its colour, as on GitHub; its text stays plain.
     * Without colour the heavy bar and the bold label still set it apart. The margin of the blocks that hold the row
     * reads as secondary text, so its bars stay apart from the text.
     */
    private List<Span> rowSpans(CommentText.Row row, String text) {
        return rowSpans(row, text, Set.of());
    }

    /** A row of laid out Markdown, the runs {@code chosen} reversed: the link Tab chose in the comment popup. */
    private List<Span> rowSpans(CommentText.Row row, String text, Set<Integer> chosen) {
        if (row.margin() > 0) {
            int cut = Math.min(row.margin(), text.length());
            List<Span> spans = new ArrayList<>();
            spans.add(Span.styled(text.substring(0, cut), theme.label()));
            spans.addAll(rowSpans(
                    new CommentText.Row(row.text(), row.kind(), row.alert(), row.runs()), text.substring(cut), chosen));
            return spans;
        }
        if (row.runs().isEmpty()) {
            return plainSpans(row, text);
        }
        if (row.kind() == CommentText.Kind.CODE) {
            return codeSpans(row, text);
        }
        return markedSpans(plainSpans(row, text), row.runs(), chosen);
    }

    private List<Span> plainSpans(CommentText.Row row, String text) {
        if (row.alert().isEmpty() || !text.startsWith(CommentText.ALERT_BAR.strip())) {
            return List.of(Span.styled(text, rowStyle(row.kind())));
        }
        Style bar = Style.EMPTY.fg(alertColor(row.alert().get()));
        int cut = Math.min(text.length(), CommentText.ALERT_BAR.length());
        if (row.kind() == CommentText.Kind.ALERT_TITLE) {
            return List.of(Span.styled(text.substring(0, cut), bar), Span.styled(text.substring(cut), bar.bold()));
        }
        return List.of(Span.styled(text.substring(0, cut), bar), Span.raw(text.substring(cut)));
    }

    /**
     * A code row in the tones of its runs: syntax in the file viewer's colours, a diff's lines in the diff's. What the
     * runs do not cover, such as the {@code …} of a row cut short, reads in the code's style.
     */
    private List<Span> codeSpans(CommentText.Row row, String text) {
        List<Span> spans = new ArrayList<>();
        SyntaxTheme syntax = CodeView.syntaxTheme(theme);
        Style plain = rowStyle(row.kind());
        int at = 0;
        for (CommentText.Run run : row.runs()) {
            int end = Math.min(text.length(), at + run.length());
            if (end > at) {
                spans.add(Span.styled(text.substring(at, end), toneStyle(run.tone(), syntax, plain)));
            }
            at = end;
        }
        if (at < text.length()) {
            spans.add(Span.styled(text.substring(at), plain));
        }
        return spans;
    }

    /**
     * A row's spans with its links and badges drawn over them: a link in the accent, underlined, a badge as a chip, its
     * label reversed and what it says in its status's colour. Deleted text is struck through and reads as secondary text,
     * so it stands apart in a terminal that draws no line.
     */
    List<Span> markedSpans(List<Span> plain, List<CommentText.Run> runs, Set<Integer> chosen) {
        List<Span> spans = new ArrayList<>();
        int index = 0;
        CommentText.Run run = runs.isEmpty() ? null : runs.getFirst();
        int left = run == null ? 0 : run.length();
        for (Span span : plain) {
            String content = span.content();
            int at = 0;
            while (at < content.length()) {
                while (run != null && left == 0) {
                    index++;
                    run = index < runs.size() ? runs.get(index) : null;
                    left = run == null ? 0 : run.length();
                }
                int end = run == null ? content.length() : Math.min(content.length(), at + left);
                String piece = content.substring(at, end).replace('\u00A0', ' ');
                spans.add(
                        run == null
                                ? Span.styled(piece, span.style())
                                : markedSpan(piece, span.style(), run, chosen.contains(index)));
                left -= end - at;
                at = end;
            }
        }
        return spans;
    }

    private Span markedSpan(String piece, Style base, CommentText.Run run, boolean chosen) {
        Style style = switch (run.tone()) {
            case MENTION, LINK -> base.patch(Style.EMPTY.fg(theme.accent()).underlined());
            case BADGE -> Style.EMPTY.reversed();
            case BADGE_VALUE -> Style.EMPTY.fg(theme.accent()).reversed().bold();
            case BADGE_PASSING -> Style.EMPTY.fg(theme.success()).reversed().bold();
            case BADGE_FAILING -> Style.EMPTY.fg(theme.error()).reversed().bold();
            case BORDER -> theme.label();
            default -> run.struck() ? base.patch(theme.label()) : base;
        };
        if (run.struck()) {
            style = style.crossedOut();
        }
        if (chosen) {
            // The link Tab chose: a link turns into a chip, a badge, already one, takes a line under it
            style = run.tone() == CommentText.Tone.LINK ? style.reversed() : style.underlined();
        }
        return Span.styled(piece, style);
    }

    private Style toneStyle(CommentText.Tone tone, SyntaxTheme syntax, Style plain) {
        return switch (tone) {
            case PLAIN -> plain;
            case KEYWORD -> syntax.style(TokenType.KEYWORD, Style.EMPTY);
            case COMMENT -> syntax.style(TokenType.COMMENT, Style.EMPTY);
            case STRING -> syntax.style(TokenType.STRING, plain);
            case NUMBER -> syntax.style(TokenType.NUMBER, plain);
            case TYPE -> syntax.style(TokenType.TYPE, plain);
            case ANNOTATION -> syntax.style(TokenType.ANNOTATION, plain);
            case FUNCTION -> syntax.style(TokenType.FUNCTION, plain);
            case ADDED -> diffStyle(DiffText.Kind.ADDED);
            case REMOVED -> diffStyle(DiffText.Kind.REMOVED);
            case HUNK -> diffStyle(DiffText.Kind.HUNK);
            case META -> Style.EMPTY.bold();
            case MENTION, LINK, BADGE, BADGE_VALUE, BADGE_PASSING, BADGE_FAILING, BORDER -> plain;
        };
    }

    /** A row of a text whose links ] chooses, with the runs of the chosen link marked. */
    List<Span> markedSpans(CommentText.Row row, Optional<CommentText.Link> chosen, int index) {
        return rowSpans(row, row.text(), LinkedText.marked(chosen, index));
    }

    private List<Span> rowSpans(CommentText.Row row) {
        return rowSpans(row, row.text());
    }

    private Color alertColor(CommentText.Alert alert) {
        return switch (alert) {
            case NOTE -> theme.accent();
            case TIP -> theme.success();
            case IMPORTANT -> theme.merged();
            case WARNING -> theme.warning();
            case CAUTION -> theme.error();
        };
    }

    private List<Line> issueHead(IssueScreen screen, Instant now) {
        if (screen.head().isEmpty()) {
            return List.of(screen.failure()
                    .map(this::failure)
                    .orElseGet(() -> pending("Asking GitHub for #" + screen.number())));
        }
        Issue issue = screen.head().get();
        List<Line> lines = new ArrayList<>();
        lines.add(line("#" + issue.number() + "  " + issue.title(), Style.EMPTY.bold()));
        lines.add(line(
                issue.repo().fullName() + " · by " + issue.author() + " · opened " + ago(issue.createdAt(), now),
                theme.label()));
        PullPlan.Status status = IssuePlan.status(issue);
        lines.add(Line.from(
                Span.styled(pad("State", LABEL_WIDTH), theme.label()),
                Span.styled(status.symbol() + " " + status.text(), toneStyle(status.tone()))));
        // Labels and assignees only when there are some: a line saying "none" would push the comments down
        if (!issue.labels().isEmpty()) {
            lines.add(field("Labels", labelSpans(issue.labels(), issue.labelColors())));
        }
        if (!issue.assignees().isEmpty()) {
            lines.add(field("Assignees", String.join(", ", issue.assignees())));
        }
        lockLine(issue.lock()).ifPresent(lines::add);
        linkedLine("Parent", related(screen.linked(), Linked.Relation.PARENT), issue.repo())
                .ifPresent(lines::add);
        subIssuesLine(related(screen.linked(), Linked.Relation.SUB_ISSUE), issue.repo())
                .ifPresent(lines::add);
        linkedLine("Blocked by", related(screen.linked(), Linked.Relation.BLOCKED_BY), issue.repo())
                .ifPresent(lines::add);
        linkedLine("Blocking", related(screen.linked(), Linked.Relation.BLOCKING), issue.repo())
                .ifPresent(lines::add);
        linkedLine("Duplicate", related(screen.linked(), Linked.Relation.DUPLICATE_OF), issue.repo())
                .ifPresent(lines::add);
        linkedLine("Linked", related(screen.linked(), Linked.Relation.CLOSED_BY), issue.repo())
                .ifPresent(lines::add);
        if (!screen.branches().isEmpty()) {
            lines.add(field(
                    screen.branches().size() == 1 ? "Branch" : "Branches",
                    screen.branches().stream()
                            .map(branch -> branch.reference(issue.repo()))
                            .collect(Collectors.joining("  "))));
        }
        lines.add(link(issue.url()));
        screen.failure().ifPresent(message -> lines.add(failure(message)));
        return lines;
    }

    /** A question waiting for Enter. */
    Line questionLine(String question) {
        return Line.from(
                Span.styled("? ", Style.EMPTY.fg(theme.warning()).bold()), Span.styled(question, Style.EMPTY.bold()));
    }

    /** Enter and Esc, with {@code middle} between them: another key the proposal accepts. */
    private Line confirmChips(List<Span> middle) {
        return confirmChips(middle, "cancel");
    }

    /** The chips under a question, Esc worded for what it leaves as it is. */
    Line confirmChips(List<Span> middle, String esc) {
        List<Span> spans = new ArrayList<>(
                List.of(Span.styled(" enter ", theme.keyChip()), Span.styled(" confirm   ", theme.keyLabel())));
        spans.addAll(middle);
        spans.add(Span.styled(" esc ", theme.keyChip()));
        spans.add(Span.styled(" " + esc, theme.keyLabel()));
        return Line.from(spans);
    }

    Line noteLine(AppState.OpenRepo.Note note) {
        if (note.info()) {
            return Line.from(Span.styled("· ", theme.label()), Span.styled(note.text(), theme.label()));
        }
        return Line.from(
                Span.styled(
                        note.ok() ? "✓ " : "✗ ",
                        Style.EMPTY
                                .fg(note.ok() ? theme.success() : theme.error())
                                .bold()),
                Span.styled(note.text(), Style.EMPTY.fg(note.ok() ? theme.success() : theme.error())));
    }

    private static List<KeyMap.Hint> bulkConfirmHints(Dashboard.Bulk.Proposal proposal) {
        return KeyMap.confirmHints(proposal.operation(), namesIssues(proposal.items()));
    }

    private static List<KeyMap.Hint> issueHints(IssueScreen issue, Optional<String> login, boolean session) {
        if (issue.proposed().isPresent()) {
            return KeyMap.confirmHints(issue.proposed().get(), true);
        }
        boolean idle = issue.running().isEmpty();
        KeyMap.Offers offers = !idle
                ? KeyMap.Offers.NONE
                : new KeyMap.Offers(
                        false,
                        Optional.empty(),
                        IssuePlan.refusal(issue.head(), PullOperation.CLOSE, login)
                                .isEmpty(),
                        IssuePlan.refusal(issue.head(), PullOperation.ASSIGN, login)
                                .isEmpty(),
                        IssuePlan.refusal(issue.head(), PullOperation.UNASSIGN, login)
                                .isEmpty(),
                        false,
                        IssuePlan.refusal(issue.head(), PullOperation.REOPEN, login)
                                .isEmpty(),
                        issue.head()
                                .map(IssuePlan::pinToggle)
                                .filter(pin -> IssuePlan.refusal(issue.head(), pin, login)
                                        .isEmpty()));
        return linkedHints(
                issue,
                session,
                KeyMap.issueHints(
                        offers,
                        issue.fromDashboard(),
                        !issue.conversation().isEmpty(),
                        idle && issue.head().isPresent(),
                        idle && replyable(issue),
                        idle && manageable(issue)));
    }

    /** Whether R can quote the row under the cursor: a diff comment is answered on GitHub, in its thread. */
    private static boolean replyable(DetailScreen detail) {
        List<Comment> rows = detail.conversation();
        return !rows.isEmpty() && !rows.get(detail.clampedCursor()).inline();
    }

    private static boolean onDescription(DetailScreen detail) {
        return !detail.conversation().isEmpty() && detail.isDescription(detail.clampedCursor());
    }

    /** What z would propose now: nothing while a change runs, or while GitHub has not said whether it is locked. */
    private static Optional<PullOperation> lockOffer(DetailScreen detail) {
        return detail.running().isEmpty() ? detail.lock().map(PullPlan::lockToggle) : Optional.empty();
    }

    /** Whether H can open the comment popup: the row under the cursor is a comment the user may hide or delete. */
    private static boolean manageable(DetailScreen detail) {
        List<Comment> rows = detail.conversation();
        int row = detail.clampedCursor();
        if (rows.isEmpty() || detail.isDescription(row)) {
            return false;
        }
        Comment comment = rows.get(row);
        return comment.identified() && PullPopup.Moderate.of(comment).isPresent();
    }

    /**
     * One tile per group. The group holding the selection takes the room and scrolls; the others show their first few
     * items, so the whole of the user's work stays in view. The selected item is shown in full underneath.
     */
    private Column dashboard(Dashboard dashboard, Optional<AuthorCount> count, int bodyRows, int inner, Instant now) {
        List<Element> parts = new ArrayList<>();
        Line status = bulkStatus(dashboard).orElseGet(() -> dashboardStatus(dashboard));
        if (status.isEmpty() && !dashboard.bulk().marked().isEmpty()) {
            status = markedStatus(dashboard.bulk().marked());
        }
        int free = bodyRows;
        Optional<String> owner = dashboard.context().owner();
        if (owner.isPresent()) {
            parts.add(cut(Text.from(Line.from(
                            Span.styled(" Context ", theme.label()),
                            Span.styled(owner.get(), Style.EMPTY.bold()),
                            Span.styled("   c to change", theme.label()))))
                    .length(1));
            free -= 1;
        }
        if (!status.isEmpty()) {
            parts.add(cut(Text.from(status)).length(1));
            free -= 1;
        }
        Dashboard.Group focus = dashboard.focus();
        Optional<Dashboard.Row> selected = dashboard.selected();
        // One column for every tile, so the rows of all of them stay in line
        ListFacts facts = ListFacts.of(Arrays.stream(Dashboard.Group.values())
                .flatMap(group -> dashboard.rows(group).stream())
                .toList());

        // On a short terminal the other tiles peek at fewer rows, so the focused tile keeps at least one
        Map<Dashboard.Group, List<Line>> peeks = new EnumMap<>(Dashboard.Group.class);
        int peekRows = 0;
        for (int limit = PEEK_ROWS; limit >= 0; limit--) {
            peeks.clear();
            peekRows = 0;
            for (Dashboard.Group group : Dashboard.Group.values()) {
                if (group != focus) {
                    List<Line> lines = peek(dashboard, group, inner, now, limit, facts);
                    peeks.put(group, lines);
                    peekRows += lines.size() + TILE_ROWS;
                }
            }
            if (free - peekRows - TILE_ROWS >= 1) {
                break;
            }
        }
        boolean showDetail = selected.isPresent() && free - peekRows - DETAIL_ROWS >= 1 + TILE_ROWS;
        int room = Math.max(1, free - peekRows - (showDetail ? DETAIL_ROWS : 0) - TILE_ROWS);

        for (Dashboard.Group group : Dashboard.Group.values()) {
            Items items = dashboard.items(group);
            String note = items instanceof Items.Ready ? tileCount(dashboard, group) : "";
            if (group != focus) {
                parts.add(fitted(group.label(), note, false, peeks.get(group)));
                continue;
            }
            List<WorkItem> rows = dashboard.rows(group);
            ListFilter filter = dashboard.filter(group);
            List<Line> lines = new ArrayList<>();
            if (rows.isEmpty()) {
                lines.add(noRows(filter, dashboard.staleHidden(group), items));
            } else {
                int cursor = dashboard.clampedCursor();
                for (int index = 0; index < rows.size(); index++) {
                    WorkItem item = rows.get(index);
                    lines.add(dashboardRow(item, index == cursor, dashboard.isMarked(item), facts, inner, now));
                }
                lines = new ArrayList<>(window(lines, cursor, Math.max(1, room - (filter.active() ? 1 : 0))));
            }
            if (filter.active()) {
                lines.add(0, filterLine(filter, inner));
            }
            parts.add(tile(group.label(), note, true, lines(lines)).fill());
        }
        if (showDetail) {
            parts.add(detail(selected.get().item(), count, inner, now));
        }
        return column(parts.toArray(Element[]::new)).fill();
    }

    /**
     * The rows a tile lists, which leaves out what an earlier tile shows. A plus says GitHub has more than the first
     * page.
     */
    private static String tileCount(Dashboard dashboard, Dashboard.Group group) {
        boolean more = dashboard.items(group) instanceof Items.Ready ready && ready.more();
        return dashboard.rows(group).size()
                + (more ? "+" : "")
                + hiddenNote(dashboard.staleHidden(group))
                + sortNote(dashboard.filter(group));
    }

    /** The first {@code limit} rows of a tile without the focus, then how many more; none leaves the count alone. */
    private List<Line> peek(
            Dashboard dashboard, Dashboard.Group group, int inner, Instant now, int limit, ListFacts facts) {
        List<WorkItem> rows = dashboard.rows(group);
        if (rows.isEmpty()) {
            return limit == 0
                    ? List.of()
                    : List.of(noRows(dashboard.filter(group), dashboard.staleHidden(group), dashboard.items(group)));
        }
        List<Line> lines = new ArrayList<>();
        for (int index = 0; index < Math.min(limit, rows.size()); index++) {
            WorkItem item = rows.get(index);
            lines.add(dashboardRow(item, false, dashboard.isMarked(item), facts, inner, now));
        }
        int more = rows.size() - limit;
        if (more > 0 && limit > 0) {
            lines.add(line("  … " + more + " more", theme.label()));
        }
        return lines;
    }

    /** Empty unless something needs the user: a missing sign in, a failure, or a load still running. */
    private Line dashboardStatus(Dashboard dashboard) {
        List<Items> all = dashboard.lists();
        if (all.stream().anyMatch(Items.NeedsSignIn.class::isInstance)) {
            return Line.from(
                    Span.styled(" ! ", Style.EMPTY.fg(theme.warning()).bold()),
                    Span.raw("Sign in to see your work: run gh auth login, or set GH_TOKEN, then press r."));
        }
        Optional<String> failed = all.stream()
                .filter(Items.Failed.class::isInstance)
                .map(items -> ((Items.Failed) items).message())
                .findFirst();
        if (failed.isPresent()) {
            return Line.from(Span.raw(" ")).append(failure(failed.get()));
        }
        Optional<String> saved =
                all.stream().map(AppView::notice).flatMap(Optional::stream).findFirst();
        if (saved.isPresent()) {
            return Line.from(Span.styled(" ! ", Style.EMPTY.fg(theme.warning()).bold()), Span.raw(saved.get()));
        }
        if (all.stream().anyMatch(Items.Loading.class::isInstance)) {
            return Line.from(Span.raw(" ")).append(pending("Asking GitHub for your work"));
        }
        return Line.empty();
    }

    /**
     * The bulk change on the marked pull requests while it runs, and what the last run reported. Empty otherwise, so the
     * status line shows what it always showed.
     */
    private Optional<Line> bulkStatus(Dashboard dashboard) {
        return bulkStatus(dashboard.bulk());
    }

    private Optional<Line> bulkStatus(Dashboard.Bulk bulk) {
        // A proposal is asked in the confirmation popup
        if (bulk.proposed().isPresent()) {
            return Optional.empty();
        }
        if (bulk.running().isPresent()) {
            Dashboard.Bulk.Running running = bulk.running().get();
            String counted = plural(String.valueOf(running.count()), running.noun());
            String text = switch (running.operation()) {
                case ASSIGN -> "Assigning you to " + counted;
                case UNASSIGN -> "Unassigning you from " + counted;
                case RELABEL -> "Changing the labels of " + counted;
                case REASSIGN -> "Changing the assignees of " + counted;
                case CLOSE_NOT_PLANNED -> "Closing " + counted + " as not planned";
                default -> running.operation().progressive() + " " + counted;
            };
            return Optional.of(pending(text + " …"));
        }
        return bulk.note()
                .map(note -> Line.from(
                        Span.styled(
                                note.ok() ? " ✓ " : " ✗ ",
                                Style.EMPTY
                                        .fg(note.ok() ? theme.success() : theme.error())
                                        .bold()),
                        Span.styled(note.text(), Style.EMPTY.fg(note.ok() ? theme.success() : theme.error()))));
    }

    /** One item is named by its number; several are counted. */
    private static String bulkQuestion(Dashboard.Bulk.Proposal proposal) {
        String pulls = items(proposal.items());
        return switch (proposal.operation()) {
            case APPROVE -> "Approve " + pulls + " as your review?";
            case WITHDRAW_REVIEW ->
                "Withdraw your review of " + pulls + "? A withdrawn approval asks for your review again; a withdrawn"
                        + " change request no longer blocks the merge.";
            case MERGE, ADMIN_MERGE ->
                "Merge " + pulls + "? Each is checked first, and merges with a merge commit where its repository allows"
                        + " one, otherwise squashed or rebased.";
            case MARK_READY -> "Mark " + pulls + " ready for review?";
            case CONVERT_TO_DRAFT ->
                proposal.items().size() == 1
                        ? "Convert " + pulls + " to a draft? It cannot merge until it is marked ready again."
                        : "Convert " + pulls + " to drafts? They cannot merge until they are marked ready again.";
            case AUTO_MERGE, DISABLE_AUTO_MERGE -> proposal.operation().label() + " on " + pulls + "?";
            case CLOSE, CLOSE_NOT_PLANNED -> closeQuestion(proposal.items(), pulls, proposal.operation());
            case REOPEN -> "Reopen " + pulls + "? Each is checked first.";
            case PIN ->
                "Pin " + pulls + " to the repository? GitHub refuses once it has as many pinned issues as it allows.";
            case UNPIN -> "Unpin " + pulls + "?";
            case LOCK -> "Lock the conversation of " + pulls + "?";
            case UNLOCK -> "Unlock the conversation of " + pulls + "?";
            case SUBSCRIBE -> "Subscribe to " + pulls + "?";
            case UNSUBSCRIBE -> "Unsubscribe from " + pulls + "?";
            case ASSIGN -> "Assign " + pulls + " to you?";
            case UNASSIGN -> "Remove you from the assignees of " + pulls + "?";
            case RENAME -> "Rename " + pulls + "?";
            case RELABEL ->
                "Change the labels of " + pulls + inRepos(proposal.items()) + ": "
                        + proposal.names().summary(Picking.LABELS, proposal.items()) + "?";
            case REASSIGN ->
                "Change the assignees of " + pulls + ": "
                        + proposal.names().summary(Picking.ASSIGNEES, proposal.items()) + "?";
            case EDIT_BODY -> "Edit the description of " + pulls + "?";
            case COMMENT -> "Comment on " + pulls + "?";
            case EDIT_COMMENT,
                    HIDE_COMMENT,
                    UNHIDE_COMMENT,
                    DELETE_COMMENT,
                    REACT,
                    COPILOT_REVIEW,
                    UPDATE_BRANCH,
                    TRANSFER,
                    CHANGE_BASE,
                    CHECK_OUT,
                    DELETE_BRANCH,
                    REVERT,
                    APPROVE_RUNS,
                    RERUN_CHECK,
                    REQUEST_REVIEWS,
                    RELATE,
                    LINK_BRANCH,
                    SWITCH_BRANCH -> proposal.operation().label() + " on " + pulls + "?";
        };
    }

    /**
     * A pull request closes without merging, an issue as completed or as not planned: the question says which applies.
     */
    private static String closeQuestion(List<WorkItem> items, String named, PullOperation operation) {
        boolean pulls = items.stream().allMatch(item -> item.kind() == WorkItem.Kind.PULL_REQUEST);
        boolean issues = items.stream().allMatch(item -> item.kind() == WorkItem.Kind.ISSUE);
        String reason = operation == PullOperation.CLOSE_NOT_PLANNED ? "as not planned" : "as completed";
        if (pulls) {
            return "Close " + named + " without merging? Each is checked first.";
        }
        if (issues) {
            return "Close " + named + " " + reason + "?";
        }
        return "Close " + named + "? Pull requests close without merging, issues " + reason + ".";
    }

    private static boolean namesIssues(List<WorkItem> items) {
        return items.stream().anyMatch(item -> item.kind() == WorkItem.Kind.ISSUE);
    }

    /**
     * On an issue screen, x goes on from not planned to a duplicate, which asks for the original among the linked issues
     * once they are read.
     */
    private List<Span> issueReasonChip(PullOperation proposed, IssueScreen issue) {
        return proposed == PullOperation.CLOSE_NOT_PLANNED && issue.linked().isPresent()
                ? List.of(Span.styled(" x ", theme.keyChip()), Span.styled(" duplicate   ", theme.keyLabel()))
                : reasonChip(proposed);
    }

    /** The chip that offers the other reason to close an issue: x switches between completed and not planned. */
    private List<Span> reasonChip(PullOperation proposed) {
        return List.of(
                Span.styled(" x ", theme.keyChip()),
                Span.styled(proposed == PullOperation.CLOSE ? " not planned   " : " completed   ", theme.keyLabel()));
    }

    /** " in 3 repositories" when the items are of several, else nothing. */
    private static String inRepos(List<WorkItem> items) {
        int repos = BulkLabels.repos(items).size();
        return repos > 1 ? " in " + repos + " repositories" : "";
    }

    /** "#42" for one item, otherwise a count with the right noun: pull requests, issues, or items when mixed. */
    private static String items(List<WorkItem> items) {
        if (items.size() == 1) {
            return "#" + items.getFirst().number();
        }
        return plural(String.valueOf(items.size()), noun(items));
    }

    private static String noun(List<WorkItem> items) {
        return Dashboard.Bulk.noun(items);
    }

    /** Shown when items are marked and nothing else needs the line: the keys that act on them are in the bar. */
    private Line markedStatus(List<WorkItem> marked) {
        return Line.from(
                marker(false, true),
                Span.raw(" "),
                Span.raw(plural(String.valueOf(marked.size()), noun(marked)) + " marked"));
    }

    /** The notice of a list that shows a saved copy because GitHub could not answer. */
    private static Optional<String> notice(Items items) {
        return items instanceof Items.Ready ready ? ready.notice() : Optional.empty();
    }

    Line warning(String text) {
        return line("! " + text, Style.EMPTY.fg(theme.warning()).bold());
    }

    /** What a group shows instead of rows: a load still running, a sign in, a failure, or that nothing is there. */
    private Line groupNote(Items items) {
        return switch (items) {
            case Items.Loading _ -> pending("Asking GitHub");
            case Items.NeedsSignIn _ -> line("Sign in to see this list", theme.label());
            case Items.Failed failed -> failure(failed.message());
            case Items.Ready _ -> line("None", theme.label());
        };
    }

    // Rows

    /** The cursor marker and, after it, an asterisk for an item marked for a bulk change: both fit the two columns. */
    private Line dashboardRow(
            WorkItem item, boolean selected, boolean marked, ListFacts facts, int inner, Instant now) {
        return crossRepoRow(item, selected, marked, "", facts, inner, now);
    }

    private Line crossRepoRow(
            WorkItem item, boolean selected, boolean marked, String kind, ListFacts facts, int inner, Instant now) {
        int repoWidth = Math.min(28, Math.max(12, inner / 4));
        Columns columns = Columns.of(
                inner - CharWidth.of(kind) - 2 - 2 - NUMBER_WIDTH - repoWidth - AGE_WIDTH, inner, true, facts);
        List<Span> spans = new ArrayList<>(
                List.of(marker(selected, marked), kindIcon(item), Span.styled(kind + number(item), theme.label())));
        spans.addAll(titleSpans(item, columns));
        spans.add(checksMark(shownChecks(item), "", columns.checks()));
        spans.addAll(labelsAndPeople(item, columns));
        spans.add(Span.styled(fit(item.repo().fullName(), repoWidth - 1) + " ", theme.label()));
        spans.add(Span.styled(padLeft(age(item.updatedAt(), now), AGE_WIDTH), ageStyle(item.updatedAt(), now)));
        return selectable(spans, selected, inner);
    }

    /**
     * What the rows of a list have to show, which gives the review, the checks and the assignee columns their cells: a
     * list where no row has any keeps them for the other columns.
     *
     * @param checks the cells of the widest checks, the space after them included; 0 when no row has any
     * @param assignees whether an issue of the issues tab is assigned
     */
    private record ListFacts(boolean reviews, int checks, boolean assignees) {

        static ListFacts ofIssues(List<WorkItem> items) {
            return new ListFacts(
                    false, 0, items.stream().anyMatch(item -> !item.assignees().isEmpty()));
        }

        static ListFacts of(List<WorkItem> items) {
            // From the highest total alone, so a check that passes never moves the columns
            int most = 0;
            for (WorkItem item : items) {
                most = Math.max(most, shownChecks(item).total());
            }
            CheckRollup widest = new CheckRollup(CheckRollup.State.SUCCESS, most, most);
            return new ListFacts(
                    showsReviews(items), most == 0 ? 0 : checksText(widest).length() + 1, false);
        }
    }

    /**
     * The widths of the title, checks, labels, assignee, author and review columns, out of the {@code free} cells a row
     * leaves them. On a narrow terminal the assignee goes first, as the selected item's facts name it too, then the
     * author and the count of the checks, then the labels, then the review, then the mark of the checks, so the title
     * keeps {@link #MIN_TITLE_WIDTH} cells.
     */
    private record Columns(int title, int checks, int labels, int assignee, int author, int review) {

        Columns withoutTitle(int cells) {
            return new Columns(title - cells, checks, labels, assignee, author, review);
        }

        static Columns of(int free, int inner, boolean withAuthor, ListFacts facts) {
            int labels = Math.min(20, Math.max(10, inner / 6));
            int author = withAuthor ? Math.min(16, Math.max(10, inner / 7)) : 0;
            int review = facts.reviews() ? REVIEW_WIDTH : 0;
            int checks = facts.checks();
            int assignee = facts.assignees() ? Math.min(18, Math.max(12, inner / 7)) : 0;
            if (free - checks - labels - assignee - author - review < MIN_ASSIGNED_TITLE) {
                assignee = 0;
            }
            if (free - checks - labels - author - review < MIN_TITLE_WIDTH) {
                author = 0;
                checks = Math.min(checks, CHECKS_MARK_WIDTH);
            }
            if (free - checks - labels - author - review < MIN_TITLE_WIDTH) {
                labels = 0;
            }
            if (free - checks - labels - author - review < MIN_TITLE_WIDTH) {
                review = 0;
            }
            if (free - checks - labels - author - review < MIN_TITLE_WIDTH) {
                checks = 0;
            }
            return new Columns(
                    Math.max(MIN_TITLE_WIDTH, free - checks - labels - assignee - author - review),
                    checks,
                    labels,
                    assignee,
                    author,
                    review);
        }
    }

    /**
     * The labels in GitHub's colours, the assignee, the author and the review decision, each in its column; a column
     * with no width is left out.
     */
    private List<Span> labelsAndPeople(WorkItem item, Columns columns) {
        List<Span> spans = new ArrayList<>();
        if (columns.labels() > 0) {
            spans.addAll(labelSpans(item.labels(), item.labelColors(), columns.labels() - 1));
            spans.add(Span.raw(" "));
        }
        if (columns.assignee() > 0) {
            spans.add(Span.styled(
                    pad(assigneeText(item.assignees(), columns.assignee() - 1), columns.assignee()), theme.label()));
        }
        if (columns.author() > 0) {
            spans.add(Span.styled(pad(fit(item.author(), columns.author() - 1), columns.author()), theme.label()));
        }
        if (columns.review() > 0) {
            spans.add(Span.styled(pad(reviewWord(item), columns.review()), reviewStyle(item)));
        }
        return spans;
    }

    /** {@code @alice +2}: the first assignee, cut to leave room for how many more there are; empty when unassigned. */
    static String assigneeText(List<String> assignees, int width) {
        if (assignees.isEmpty()) {
            return "";
        }
        String more = assignees.size() == 1 ? "" : " +" + (assignees.size() - 1);
        return fit("@" + assignees.getFirst(), width - more.length()) + more;
    }

    /** The checks a row shows: those of an open pull request, once read; none for a closed one or an issue. */
    private static CheckRollup shownChecks(WorkItem item) {
        return item.kind() == WorkItem.Kind.PULL_REQUEST && item.state() == WorkItem.State.OPEN
                ? item.checks().orElse(CheckRollup.NONE)
                : CheckRollup.NONE;
    }

    /**
     * Whether any of {@code items} shows a review decision: the review column takes its cells only then, so a
     * repository that requires no review keeps its author column.
     */
    static boolean showsReviews(List<WorkItem> items) {
        return items.stream().anyMatch(item -> !reviewWord(item).isEmpty());
    }

    /**
     * An open pull request's review decision as a symbol and a word, so it reads without colour too: empty when GitHub
     * gave none, while it is read, and on an issue or a closed pull request.
     */
    static String reviewWord(WorkItem item) {
        if (item.kind() != WorkItem.Kind.PULL_REQUEST || item.state() != WorkItem.State.OPEN) {
            return "";
        }
        return switch (item.review()) {
            case APPROVED -> "✓ approved";
            case CHANGES_REQUESTED -> "✗ changes";
            case REQUIRED -> "○ awaiting";
            case NONE, UNKNOWN -> "";
        };
    }

    /** The review decision in words, for the selected item's facts: empty when the row shows none. */
    private static String reviewFact(WorkItem item) {
        return reviewWord(item).isEmpty() ? "" : reviewWords(item.review());
    }

    static String reviewWords(ReviewDecision review) {
        return switch (review) {
            case APPROVED -> "approved";
            case CHANGES_REQUESTED -> "changes requested";
            case REQUIRED -> "review required";
            case NONE, UNKNOWN -> "";
        };
    }

    private Style reviewStyle(WorkItem item) {
        return switch (item.review()) {
            case APPROVED -> Style.EMPTY.fg(theme.success());
            case CHANGES_REQUESTED -> Style.EMPTY.fg(theme.error());
            case REQUIRED -> Style.EMPTY.fg(theme.warning());
            case NONE, UNKNOWN -> theme.label();
        };
    }

    /**
     * A pull request shows its author and branch, an issue its labels and assignee; the status and the age are the same
     * for both.
     */
    private Line listRow(
            Section section,
            WorkItem item,
            boolean selected,
            boolean marked,
            Optional<AgentQuestion> agent,
            ListFacts facts,
            int inner,
            Instant now) {
        boolean pulls = section == Section.PULLS;
        int branchWidth = pulls ? Math.min(24, Math.max(10, inner / 5)) : 0;
        Columns columns = Columns.of(inner - 2 - 2 - NUMBER_WIDTH - branchWidth - 9 - AGE_WIDTH, inner, pulls, facts);
        List<Span> spans = new ArrayList<>(
                List.of(marker(selected, marked), kindIcon(item), Span.styled(number(item), theme.label())));
        // Never dropped, as the place in a stack is: on a short row it keeps its symbol, and the title gives up the
        // cells
        String working = agent.map(run -> run.status().symbol()
                        + (columns.title() - numberOverflow(item) < MIN_AGENT_TITLE ? " " : " agent "))
                .orElse("");
        agent.ifPresent(run -> spans.add(Span.styled(working, agentView.agentStyle(run.status()))));
        spans.addAll(titleSpans(item, columns.withoutTitle(CharWidth.of(working))));
        spans.add(checksMark(shownChecks(item), "", columns.checks()));
        spans.addAll(labelsAndPeople(item, columns));
        // A pull request's branch is a name to act on
        if (pulls) {
            spans.add(Span.styled(pad(fit(item.branch().orElse(""), branchWidth - 1), branchWidth), referenceStyle()));
        }
        // A pinned issue comes first whatever its age: the word says why it breaks the order
        String status = item.pinned() && item.state() == WorkItem.State.OPEN ? "pinned" : statusWord(item);
        spans.add(Span.styled(pad(status, 9), statusStyle(item)));
        spans.add(Span.styled(padLeft(age(item.updatedAt(), now), AGE_WIDTH), ageStyle(item.updatedAt(), now)));
        return selectable(spans, selected, inner);
    }

    /**
     * The title in its column, after the pull request's place in its stack ({@code ⧉ 3/5}) or the issue's place among
     * sub-issues: {@code ↳#12} names its parent, {@code [3/4]} counts its closed sub-issues. The tag takes its cells
     * from the title, so the columns stay in line, and is dropped before the title when the row is short.
     */
    private List<Span> titleSpans(WorkItem item, Columns columns) {
        int room = Math.max(1, columns.title() - 1 - numberOverflow(item));
        String tag = stackTag(item) + familyTag(item);
        int tagWidth = CharWidth.of(tag);
        if (tag.isEmpty() || room - tagWidth < MIN_TAGGED_TITLE) {
            return List.of(Span.raw(fit(item.title(), room) + " "));
        }
        return List.of(Span.styled(tag, theme.label()), Span.raw(fit(item.title(), room - tagWidth) + " "));
    }

    /** The run that works on {@code item} now: one, however many do. */
    private static Optional<AgentQuestion> agentWorking(AgentState agents, WorkItem item) {
        return agents.working(item);
    }

    /** The title cells from which a row spells out that an agent works on it. */
    private static final int MIN_AGENT_TITLE = 24;

    /** The fewest title cells left beside a sub-issue tag: on a narrower row the title wins. */
    private static final int MIN_TAGGED_TITLE = 8;

    /**
     * {@code ⧉ 3/5 } on a pull request that is the third of a stack of five, counted from the bottom: text, so it reads
     * without colour; empty otherwise.
     */
    static String stackTag(WorkItem item) {
        return item.stack()
                .map(place -> "⧉ " + place.position() + "/" + place.size() + " ")
                .orElse("");
    }

    /** {@code stack #397 · 3 of 5 · into main}: where a pull request stands in its stack, and where the stack merges. */
    static String stackFact(StackPlace place) {
        return "stack #" + place.stack() + " · " + place.position() + " of " + place.size()
                + (place.base().isEmpty() ? "" : " · into " + place.base());
    }

    /**
     * {@code ⊘ } on an issue an open issue blocks, {@code ↳#12 } on a sub-issue, {@code [3/4] } on a parent, each that
     * applies; empty otherwise.
     */
    static String familyTag(WorkItem item) {
        Family family = item.family();
        StringBuilder tag = new StringBuilder();
        if (family.isBlocked()) {
            tag.append("⊘ ");
        }
        family.parent()
                .ifPresent(parent ->
                        tag.append("↳").append(parent.reference(item.repo())).append(' '));
        if (family.isParent()) {
            tag.append('[')
                    .append(family.subIssuesDone())
                    .append('/')
                    .append(family.subIssues())
                    .append("] ");
        }
        return tag.toString();
    }

    /** The number in its column, and a space after it even when it is wider than the column. */
    private static String number(WorkItem item) {
        return pad("#" + item.number(), NUMBER_WIDTH + numberOverflow(item));
    }

    /** The cells a number from #100000 up takes past its column: the title gives them up, so the row keeps its width. */
    private static int numberOverflow(WorkItem item) {
        return Math.max(0, CharWidth.of("#" + item.number()) + 1 - NUMBER_WIDTH);
    }

    /** The state as a symbol, so it reads without colour too. */
    private Span kindIcon(WorkItem item) {
        String icon = switch (item.state()) {
            case MERGED -> "◆ ";
            case CLOSED -> "✓ ";
            case OPEN -> item.draft() ? "◌ " : "● ";
        };
        return Span.styled(icon, statusStyle(item));
    }

    /** Title, facts and link of the selected item: the whole record, since the rows cut it short. */
    private Element detail(WorkItem item, Optional<AuthorCount> count, int inner, Instant now) {
        String kind =
                item.kind() == WorkItem.Kind.PULL_REQUEST ? "pull request" : item.pinned() ? "pinned issue" : "issue";
        String updated = ago(item.updatedAt(), now);
        List<Span> heading =
                new ArrayList<>(List.of(Span.styled("#" + item.number() + "  " + item.title(), Style.EMPTY.bold())));
        if (!item.labels().isEmpty()) {
            heading.add(Span.raw("  "));
            heading.addAll(labelSpans(item.labels(), item.labelColors()));
        }
        List<String> facts = new ArrayList<>(List.of(kind, item.repo().fullName(), "by " + item.author(), updated));
        if (item.kind() == WorkItem.Kind.ISSUE && !item.assignees().isEmpty()) {
            facts.add(1, "assigned to " + String.join(", ", item.assignees()));
        }
        if (!reviewFact(item).isEmpty()) {
            facts.add(1, reviewFact(item));
        }
        item.stack().ifPresent(place -> facts.add(1, stackFact(place)));
        item.family().parent().ifPresent(parent -> facts.add("sub-issue of " + parent.reference(item.repo())));
        if (item.family().isParent()) {
            facts.add(item.family().subIssuesDone() + " of " + item.family().subIssues() + " sub-issues closed");
        }
        if (item.family().isBlocked()) {
            facts.add("blocked by " + plural(String.valueOf(item.family().blockedBy()), "open issue"));
        }
        if (item.family().isBlocking()) {
            facts.add("blocking " + plural(String.valueOf(item.family().blocking()), "issue"));
        }
        List<Line> lines = List.of(
                Line.from(heading),
                Line.from(
                        Span.styled(statusWord(item), statusStyle(item).bold()),
                        Span.styled(" · " + String.join(" · ", facts), theme.label())),
                link(item.url()));
        String title = "Selected";
        return fitted(title, authorNote(title, item.author(), item.kind(), item.state(), count, inner), false, lines);
    }

    /**
     * What the author has open in the repository, for the title of a tile: a long login is cut so the counts stay. Empty
     * until GitHub counted them, and when its count leaves out the open item itself: that count is wrong.
     */
    private static String authorNote(
            String title,
            String login,
            WorkItem.Kind kind,
            WorkItem.State itemState,
            Optional<AuthorCount> count,
            int inner) {
        boolean open = itemState == WorkItem.State.OPEN;
        return count.filter(known -> !open || (kind == WorkItem.Kind.PULL_REQUEST ? known.pulls() : known.issues()) > 0)
                .map(known -> {
                    String has = " has " + openWords(known) + " open here";
                    // The space around the title, the dot before the login, and a mark while the tile is read again
                    int room = Math.max(1, inner - title.length() - has.length() - 6);
                    return "· "
                            + (CharWidth.of(login) <= room
                                    ? login
                                    : fit(login, room).strip()) + has;
                })
                .orElse("");
    }

    private static String openWords(AuthorCount count) {
        String pulls = plural(String.valueOf(count.pulls()), "PR");
        String issues = plural(String.valueOf(count.issues()), "issue");
        if (count.pulls() == 0 && count.issues() == 0) {
            return "nothing";
        }
        return count.issues() == 0 ? pulls : count.pulls() == 0 ? issues : pulls + " and " + issues;
    }

    private static String statusWord(WorkItem item) {
        // GitHub keeps a closed draft marked as a draft: its state says more
        if (item.draft() && item.state() == WorkItem.State.OPEN) {
            return "draft";
        }
        return switch (item.state()) {
            case OPEN -> "open";
            case CLOSED -> "closed";
            case MERGED -> "merged";
        };
    }

    private Style statusStyle(WorkItem item) {
        return switch (item.state()) {
            case MERGED -> Style.EMPTY.fg(theme.merged());
            case OPEN -> item.draft() ? theme.label() : Style.EMPTY.fg(theme.success());
            case CLOSED -> theme.label();
        };
    }

    Span marker(boolean selected) {
        return Span.styled(
                selected ? "› " : "  ", Style.EMPTY.fg(theme.accent()).bold());
    }

    private static final String MARK = "*";

    /**
     * The first two columns of a row on a main screen whose items {@code space} marks: the cursor, then an asterisk
     * when marked. A popup has a {@link #checkbox} instead.
     */
    Span marker(boolean selected, boolean marked) {
        return Span.styled(
                (selected ? "›" : " ") + (marked ? MARK : " "),
                Style.EMPTY.fg(theme.accent()).bold());
    }

    /** The columns of a {@link #checkbox}. */
    static final int CHECKBOX_WIDTH = 4;

    /** What {@code space} ticks in a popup. */
    static Span checkbox(boolean ticked) {
        return Span.styled(box(ticked), Style.EMPTY.bold());
    }

    /** As {@link #checkbox(boolean)}, blank on a row that {@code space} refuses. */
    static Span checkbox(boolean ticked, boolean tickable) {
        return ticked || tickable ? checkbox(ticked) : Span.raw(" ".repeat(CHECKBOX_WIDTH));
    }

    private static String box(boolean ticked) {
        return ticked ? "[x] " : "[ ] ";
    }

    /** The selected row is highlighted across the whole tile, so the eye finds it at once. */
    Line selectable(List<Span> spans, boolean selected, int inner) {
        Line row = Line.from(spans);
        if (!selected) {
            return row;
        }
        int gap = inner - row.width();
        if (gap > 0) {
            row = row.append(Span.raw(" ".repeat(gap)));
        }
        return row.patchStyle(theme.selected());
    }

    /** Activity under a week, for {@link #ageStyle}. */
    static final Duration RECENT = Duration.ofDays(7);

    /** Past this, an item is idle: the same month as the stale filter ({@code h}). */
    static final Duration IDLE = Duration.ofDays(30);

    /** The last activity by how fresh it is: green within a week, yellow within a month, red after. */
    private Style ageStyle(Instant updated, Instant now) {
        if (!theme.color()) {
            return theme.label();
        }
        Duration gap = Duration.between(updated, now);
        Color color = gap.compareTo(RECENT) < 0
                ? theme.success()
                : gap.compareTo(IDLE) <= 0 ? theme.warning() : theme.error();
        return Style.EMPTY.fg(color);
    }

    /** The age in words: "just now", or "5m ago". */
    static String ago(Instant at, Instant now) {
        String age = age(at, now);
        return age.equals("now") ? "just now" : age + " ago";
    }

    /** Short relative age, as in lists: now, 5m, 3h, 2d, 4mo, 1y. */
    static String age(Instant updated, Instant now) {
        Duration gap = Duration.between(updated, now);
        long minutes = gap.toMinutes();
        if (minutes < 1) {
            return "now";
        }
        if (minutes < 60) {
            return minutes + "m";
        }
        long hours = gap.toHours();
        if (hours < 24) {
            return hours + "h";
        }
        long days = gap.toDays();
        if (days < 30) {
            return days + "d";
        }
        if (days < 365) {
            return days / 30 + "mo";
        }
        return days / 365 + "y";
    }

    /** The slice of rows that holds the cursor, kept near the middle so the selection stays in view. */
    static List<Line> window(List<Line> lines, int cursorLine, int room) {
        int start = windowStart(lines.size(), cursorLine, room);
        return lines.subList(start, Math.min(lines.size(), start + room));
    }

    /** The first of {@code size} rows that {@link #window} shows: a long list draws only the rows from there. */
    static int windowStart(int size, int cursorLine, int room) {
        return Clamp.to(cursorLine - room / 2, size - room);
    }

    /**
     * The first row shown of a text scrolled to {@code scroll}, moved as little as it takes to keep {@code cursor} in
     * view: a terminal made smaller leaves the scroll as it was.
     */
    private static int startWith(int cursor, int scroll, int size, int visible) {
        int start = Math.max(Math.min(scroll, cursor), cursor - visible + 1);
        return Clamp.to(start, size - visible);
    }

    // Overview facts

    static String plural(String count, String noun) {
        return plural(count, noun, noun + "s");
    }

    private static String plural(String count, String one, String many) {
        return count + " " + ("1".equals(count) ? one : many);
    }

    /** A branch, a repository or an upstream: what the user acts on, in its own colour. */
    Style referenceStyle() {
        return Style.EMPTY.fg(theme.reference());
    }

    private Span quiet(String text) {
        return Span.styled(text, theme.label());
    }

    /** The branch by name, then how it stands against its upstream: up to date, or ahead and behind. */
    private List<Span> branchSpans(AppState.OpenRepo open) {
        if (open.path().isEmpty() || open.git().isEmpty()) {
            return List.of(quiet(open.path().isEmpty() ? "no clone" : "reading"));
        }
        GitStatus git = open.git().get();
        if (git.detached()) {
            return List.of(Span.styled("not on a branch (detached HEAD)", Style.EMPTY.fg(theme.warning())));
        }
        Span branch = Span.styled(git.branch(), referenceStyle().bold());
        if (git.upstream().isEmpty()) {
            return List.of(branch, quiet(", "), Span.styled("no upstream branch", Style.EMPTY.fg(theme.warning())));
        }
        Span upstream = Span.styled(git.upstream().get(), referenceStyle());
        if (git.ahead() == 0 && git.behind() == 0) {
            return List.of(
                    branch,
                    quiet(", "),
                    Span.styled("up to date", Style.EMPTY.fg(theme.success())),
                    quiet(" with "),
                    upstream);
        }
        String moved = (git.ahead() > 0 ? git.ahead() + " ahead" : "")
                + (git.ahead() > 0 && git.behind() > 0 ? ", " : "")
                + (git.behind() > 0 ? git.behind() + " behind" : "");
        return List.of(branch, quiet(", "), Span.styled(moved, Style.EMPTY.fg(theme.warning())), quiet(" "), upstream);
    }

    /** No change reads as done; uncommitted changes as something to look at. */
    private List<Span> changesSpans(AppState.OpenRepo open) {
        if (open.git().isEmpty()) {
            return List.of(quiet(open.path().isEmpty() ? "" : "reading"));
        }
        GitStatus git = open.git().get();
        if (git.clean()) {
            return List.of(Span.styled("none", Style.EMPTY.fg(theme.success())));
        }
        return List.of(
                Span.styled(RepoPlan.changesWords(git), Style.EMPTY.fg(theme.warning())), quiet(", not committed"));
    }

    /** A fork names its upstream; not being one is a plain fact, so it reads as secondary text. */
    private List<Span> forkSpans(AppState.OpenRepo open) {
        if (open.info().isEmpty()) {
            return List.of(quiet("asking GitHub"));
        }
        List<Span> spans = new ArrayList<>();
        switch (open.info().get()) {
            case RepoInfo.Details details
            when details.fork() -> {
                spans.add(Span.raw("fork of "));
                spans.add(
                        Span.styled(details.parent().map(RepoRef::fullName).orElse("its upstream"), referenceStyle()));
            }
            case RepoInfo.Details _ -> spans.add(quiet("not a fork"));
            case RepoInfo.Unavailable unavailable ->
                spans.add(Span.styled(unavailable.reason(), Style.EMPTY.fg(theme.error())));
            case RepoInfo.Gone _ -> spans.add(Span.styled("not on GitHub any more", Style.EMPTY.fg(theme.warning())));
        }
        if (open.info().get() instanceof RepoInfo.Details details && details.archived()) {
            spans.add(quiet(" · "));
            spans.add(Span.styled("archived", Style.EMPTY.fg(theme.warning())));
        }
        return spans;
    }

    /** The topics GitHub shows on the repository's page, in its order; nothing when GitHub did not describe it. */
    private List<Span> topicSpans(AppState.OpenRepo open) {
        if (!(open.info().orElse(null) instanceof RepoInfo.Details details)) {
            return List.of();
        }
        if (details.topics().isEmpty()) {
            return List.of(quiet("asking GitHub"));
        }
        if (details.topics().get().isEmpty()) {
            return List.of(quiet("none"));
        }
        List<Span> spans = new ArrayList<>();
        for (String topic : details.topics().get()) {
            if (!spans.isEmpty()) {
                spans.add(quiet(" · "));
            }
            spans.add(Span.styled(topic, referenceStyle()));
        }
        return spans;
    }

    private static String defaultBranch(AppState.OpenRepo open) {
        return open.info()
                .filter(RepoInfo.Details.class::isInstance)
                .map(info -> ((RepoInfo.Details) info).defaultBranch())
                .orElse("");
    }

    /** The operation running now, what the last one reported, or why the branch cannot be updated. */
    private List<Line> overviewActivity(AppState.OpenRepo open, RepoPlan plan) {
        List<Line> lines = new ArrayList<>();
        open.running().ifPresent(operation -> lines.add(pending(operation.label() + " running")));
        open.note().ifPresent(note -> lines.add(noteLine(note)));
        if (blockedShown(open, plan)) {
            plan.blocked().ifPresent(reason -> lines.add(line(reason, theme.label())));
        }
        return lines;
    }

    /** How many lines {@link #overviewActivity} takes under the files. */
    private static int activityRows(AppState.OpenRepo open, RepoPlan plan) {
        return (open.running().isPresent() ? 1 : 0)
                + (open.note().isPresent() ? 1 : 0)
                + (blockedShown(open, plan) && plan.blocked().isPresent() ? 1 : 0);
    }

    /** Whether the reason the branch cannot update is shown: a refused u already says it in the note, once. */
    private static boolean blockedShown(AppState.OpenRepo open, RepoPlan plan) {
        boolean said = open.note()
                .filter(note -> plan.blocked().map(note.text()::equals).orElse(false))
                .isPresent();
        return open.running().isEmpty() && plan.update().isEmpty() && !said;
    }

    /** The watch popup's question, naming the repository and what the new state notifies of. */
    static String watchQuestion(RepoRef repo, Subscription state) {
        return switch (state) {
            case SUBSCRIBED -> "Watch " + repo.fullName() + "? GitHub notifies you of every conversation in it.";
            case UNSUBSCRIBED ->
                "Stop watching " + repo.fullName() + "? GitHub notifies you only when you take part or are mentioned.";
            case IGNORED -> "Ignore " + repo.fullName() + "? GitHub never notifies you of it, not even when mentioned.";
        };
    }

    /** Names the operation's outcome in plain words, and the exact change it will make. */
    private static String proposal(
            AppState.OpenRepo open, RepoPlan plan, RepoOperation operation, Optional<String> login) {
        if (operation == RepoOperation.ADD_FORK_REMOTE) {
            return "Add and fetch " + open.repo().fullName() + " as remote "
                    + open.repo().owner() + "?";
        }
        if (operation == RepoOperation.TRACK_DEFAULT) {
            return RepoPlan.trackDefault(open, login).map(RepoPlan.Offer::text).orElse(operation.label()) + "?";
        }
        if (operation == RepoOperation.STAR || operation == RepoOperation.UNSTAR) {
            return RepoPlan.starOffer(open)
                            .map(RepoPlan.Offer::text)
                            .orElse(operation.label() + " " + open.repo().fullName())
                    + "?";
        }
        if (operation == RepoOperation.RESET) {
            return RepoPlan.reset(open).map(RepoPlan.Offer::text).orElse("Reset the clone") + "?";
        }
        if (operation == RepoOperation.TRUST) {
            return "Trust " + open.path().map(Object::toString).orElse("this folder") + " and run git in it?";
        }
        if (operation == RepoOperation.PUSH) {
            return RepoPlan.pushWords(open) + "?";
        }
        if (operation == RepoOperation.CREATE_BRANCH) {
            String name = open.work()
                    .popup()
                    .filter(RepoPopup.Branches.class::isInstance)
                    .flatMap(popup -> ((RepoPopup.Branches) popup).chosen())
                    .orElse("the branch");
            GitStatus git = open.git().orElseThrow();
            String from = git.detached() ? "the checked-out commit" : git.branch();
            return "Create the branch " + name + " from " + from + " and switch to it?"
                    + (git.clean() ? "" : " Your changes come along.");
        }
        if (operation == RepoOperation.PULL) {
            return RepoPlan.pullBranch(open).map(RepoPlan.Offer::text).orElse("Pull the branch") + "?";
        }
        if (operation == RepoOperation.SWITCH_AND_UPDATE && plan.update().isEmpty()) {
            Optional<String> text = RepoPlan.defaultBranchChoices(open).stream()
                    .filter(offer -> offer.operation() == operation)
                    .map(RepoPlan.Offer::text)
                    .findFirst();
            if (text.isPresent()) {
                return text.get() + "?";
            }
        }
        if (operation == RepoOperation.UPDATE_DEFAULT) {
            String branch = RepoPlan.defaultBranch(open).orElse("the default branch");
            String current = open.git().map(GitStatus::branch).orElse("the current branch");
            return "Update " + branch + " from its upstream, staying on " + current + "?";
        }
        if (operation == RepoOperation.DELETE_BRANCH) {
            return deletionOf(open)
                    .map(choice -> "Delete "
                            + (choice.deletions().size() == 1
                                    ? choice.deletions().getFirst().branch()
                                    : choice.deletions().size() + " branches")
                            + " " + choice.where() + "?")
                    .orElse("Delete the branch?");
        }
        if (operation == RepoOperation.SWITCH_BRANCH) {
            String to = open.work()
                    .popup()
                    .filter(RepoPopup.Branches.class::isInstance)
                    .flatMap(popup -> ((RepoPopup.Branches) popup).chosen())
                    .orElse("the branch");
            String from = open.git().map(GitStatus::branch).orElse("the current branch");
            return "Switch from " + from + " to " + to + " and update it?";
        }
        return plan.update()
                        .or(plan::cloneOffer)
                        .filter(offer -> offer.operation() == operation)
                        .map(RepoPlan.Offer::text)
                        .or(() -> plan.syncFork()
                                .filter(offer -> offer.operation() == operation)
                                .map(RepoPlan.Offer::text))
                        .orElse(operation.label() + " " + open.repo().fullName())
                + "?";
    }

    // Status bar

    /**
     * Key chips, most useful first. When they do not fit, hints are dropped from the middle of the list rather than
     * cut at the edge: the first ones and the last two, help and quit, always stay.
     */
    private Element statusBar(AppState state, int width, List<KeyMap.Hint> keys) {
        Element label = statusLabel(state, width);
        int room = width - 1 - statusLabelWidth(state, width);
        List<KeyMap.Hint> hints = new ArrayList<>(keys);
        // Esc keeps its chip on a narrow bar; where it goes back to is in the header
        if (chipsWidth(hints) > room) {
            hints.replaceAll(hint -> hint.label().startsWith("back to ") ? new KeyMap.Hint(hint.key(), "back") : hint);
        }
        while (hints.size() > 3 && chipsWidth(hints) > room) {
            hints.remove(hints.size() - 3);
        }
        List<Span> spans = new ArrayList<>();
        spans.add(Span.raw(" "));
        for (KeyMap.Hint hint : hints) {
            spans.add(Span.styled(" " + hint.key() + " ", theme.keyChip()));
            spans.add(Span.styled(" " + hint.label() + " ", theme.keyLabel()));
        }
        return row(cut(Text.from(Line.from(spans))).fill(), label).length(1);
    }

    private static int chipsWidth(List<KeyMap.Hint> hints) {
        return hints.stream()
                .mapToInt(hint -> CharWidth.of(hint.key()) + CharWidth.of(hint.label()) + 4)
                .sum();
    }

    /** Whether Enter on the tab on screen asks GitHub's search for the keyword typed, rather than opening an item. */
    private static boolean searchable(RepoWork work) {
        return switch (work.section()) {
            case PULLS -> work.pulls().wantsSearch();
            case ISSUES -> work.issues().wantsSearch();
            case DISCUSSIONS -> work.discussions().wantsSearch();
            default -> false;
        };
    }

    static List<KeyMap.Hint> hintsFor(AppState state) {
        return hintsFor(state, WIDE);
    }

    /** The keys of the screen on view at {@code width}: from {@link #WIDE} the overview has a README tile to focus. */
    static List<KeyMap.Hint> hintsFor(AppState state, int width) {
        if (state.jump().isPresent())
            return withTextSearch(
                    KeyMap.withRepository(
                            List.of(
                                    new KeyMap.Hint("o", "browser"),
                                    new KeyMap.Hint("esc", "back"),
                                    new KeyMap.Hint("q", "quit")),
                            state.screen() == Screen.SEARCH && state.jump().get() instanceof CodeJump.File),
                    state);
        if (state.profile() != null && state.quitAsked()) return KeyMap.QUIT_HINTS;
        if (state.profile() != null && state.doctor().isPresent()) return KeyMap.DOCTOR_HINTS;
        if (state.profile() != null && state.profile().packages() != null) {
            var p = state.profile().packages();
            var hints = new ArrayList<KeyMap.Hint>();
            hints.add(new KeyMap.Hint("esc", p.versions() == null ? "back to profile" : "back to packages"));
            if (p.list().selected() != null) {
                if (p.versions() == null) hints.add(new KeyMap.Hint("enter", "versions"));
                hints.add(new KeyMap.Hint("r", "refresh"));
                if (!p.list().selected().url().isBlank()) hints.add(new KeyMap.Hint("o", "browser"));
            } else {
                hints.add(new KeyMap.Hint("r", "refresh"));
            }
            if (!p.shown().items().isEmpty()) hints.add(new KeyMap.Hint("↑↓", "move"));
            hints.add(new KeyMap.Hint("?", "help"));
            hints.add(new KeyMap.Hint("q", "quit"));
            return KeyMap.withCopyLink(hints);
        }
        if (state.profile() != null)
            return List.of(
                    new KeyMap.Hint("esc", state.profileBack().isEmpty() ? "back" : "back to @" + state.profileBack()),
                    new KeyMap.Hint("enter", "open"),
                    new KeyMap.Hint("P", "packages"),
                    new KeyMap.Hint("A", "activity"),
                    new KeyMap.Hint("r", "refresh"),
                    new KeyMap.Hint("o", "browser"),
                    new KeyMap.Hint("O", "copy"),
                    new KeyMap.Hint("↑↓", "move"),
                    new KeyMap.Hint("?", "help"),
                    new KeyMap.Hint("q", "quit"));
        return KeyMap.withCopyLink(screenHints(state, width));
    }

    /**
     * The comment popup's keys, with Tab after the scroll when its text holds a link, and o and Enter once Tab chose one:
     * Enter only for an issue or a pull request, of this repository or another, which it opens here.
     */
    private static List<KeyMap.Hint> withReaderLinks(
            List<KeyMap.Hint> hints, AppState.Reader reader, AppState.OpenRepo open, int width) {
        boolean author = ProfileModel.profiled(reader.comment().author());
        List<CommentText.Link> links = CommentText.links(
                CommentText.layout(reader.comment().body(), readerTextWidth(width), open.textLinks()));
        if (links.isEmpty()) {
            return KeyMap.withAuthor(hints, author);
        }
        List<KeyMap.Hint> shown = new ArrayList<>(hints);
        List<KeyMap.Hint> added = new ArrayList<>(List.of(new KeyMap.Hint("tab", "link")));
        if (reader.link() >= 0 && reader.link() < links.size()) {
            String target = links.get(reader.link()).target();
            boolean here = (open.work().discussion().isPresent()
                            && TextLinks.Destination.parse(target).isPresent())
                    || links.get(reader.link()).mention()
                    || TextLinks.Destination.directLink(target).isPresent()
                    || CommentText.numbered(target).isPresent();
            if (here) {
                added.add(new KeyMap.Hint("enter", "open"));
            }
            added.add(new KeyMap.Hint("o", "browser"));
        }
        // J lists the issues and pull requests of the text: before the last two hints, it drops first on a narrow bar
        boolean items = open.work()
                        .discussion()
                        .filter(screen -> !TextLinks.discussion(screen, links, open.repo())
                                .rows()
                                .isEmpty())
                        .isPresent()
                || open.work()
                        .detail()
                        .filter(detail -> !TextLinks.of(
                                        "",
                                        "",
                                        links,
                                        open.repo(),
                                        Optional.of(new ItemRef(open.repo(), detail.number())),
                                        List.of())
                                .rows()
                                .isEmpty())
                        .isPresent();
        shown.addAll(1, added);
        if (items) {
            shown.add(Math.max(0, shown.size() - 2), KeyMap.TEXT_LINKS_HINT);
        }
        return KeyMap.withAuthor(List.copyOf(shown), author);
    }

    /**
     * The keys of a release's notes, an alert's text, a Markdown file or the README with a link: ] after the scroll,
     * then, once it chose one, Enter for an issue or a pull request, which opens here, and o for any link.
     */
    private static List<KeyMap.Hint> withTextLinks(List<KeyMap.Hint> hints, AppState state, int width) {
        Optional<LinkedText> text = LinkedText.of(state, width);
        if (text.isEmpty() || text.get().links().isEmpty()) {
            return hints;
        }
        List<CommentText.Link> links = text.get().links();
        Optional<CommentText.Link> chosen =
                text.get().chosen(state.open().work().link());
        List<KeyMap.Hint> shown = new ArrayList<>();
        for (KeyMap.Hint hint : hints) {
            // The chosen link takes Enter and o from the page while it is chosen
            boolean taken = chosen.isPresent()
                    && (hint.key().equals("enter") || hint.key().equals("o"));
            if (!taken) {
                shown.add(hint);
            }
        }
        int scroll = shown.stream().map(KeyMap.Hint::key).toList().indexOf("↑↓");
        shown.addAll(scroll < 0 ? Math.min(1, shown.size()) : scroll + 1, linkHints(chosen));
        // J lists the issues and pull requests of the text: before the last two hints, it drops first on a narrow bar
        if (linksToItem(links)) {
            shown.add(Math.max(0, shown.size() - 2), KeyMap.TEXT_LINKS_HINT);
        }
        return List.copyOf(shown);
    }

    /** The keys that act on the links of a text: ], then Enter and o once one is chosen. */
    static List<KeyMap.Hint> linkHints(Optional<CommentText.Link> chosen) {
        List<KeyMap.Hint> hints = new ArrayList<>(List.of(KeyMap.LINK_HINT));
        if (chosen.isPresent()) {
            if (chosen.get().mention()
                    || TextLinks.Destination.directLink(chosen.get().target()).isPresent()
                    || CommentText.numbered(chosen.get().target()).isPresent()) {
                hints.add(new KeyMap.Hint("enter", "open"));
            }
            hints.add(new KeyMap.Hint("o", "browser"));
        }
        return hints;
    }

    private static boolean linksToItem(List<CommentText.Link> links) {
        return links.stream()
                .anyMatch(link -> link.mention()
                        || TextLinks.Destination.directLink(link.target()).isPresent()
                        || CommentText.numbered(link.target()).isPresent());
    }

    static List<KeyMap.Hint> textLinksHints(TextLinks list) {
        return list.rows().isEmpty()
                ? List.of(new KeyMap.Hint("esc", "close"), new KeyMap.Hint("q", "quit"))
                : KeyMap.LINKS_HINTS;
    }

    private static List<KeyMap.Hint> screenHints(AppState state, int width) {
        List<KeyMap.Hint> hints = plainHints(state, width);
        return TextLinks.shown(state, width).isPresent() ? hints : withTextSearch(hints, state);
    }

    /** {@code hints} with the keys of the search in the text on screen, where {@code /} takes one. */
    private static List<KeyMap.Hint> withTextSearch(List<KeyMap.Hint> hints, AppState state) {
        if (TextSearch.place(state).isEmpty()) {
            return hints;
        }
        Optional<TextSearch> search = TextSearch.shown(state);
        if (search.isEmpty()) {
            return KeyMap.withFind(hints);
        }
        if (search.get().typing()) {
            return KeyMap.FIND_HINTS;
        }
        // The comment popup opened on a match of its conversation closes first, and the search stays
        boolean clears = state.jump().isPresent()
                || state.reader().isEmpty()
                || search.get().inReader();
        return KeyMap.withFound(hints, clears);
    }

    private static List<KeyMap.Hint> plainHints(AppState state, int width) {
        boolean asks = AgentTarget.on(state, width).isPresent()
                || AgentTarget.cloudIssue(state, width).isPresent();
        if (state.quitAsked()) {
            return KeyMap.QUIT_HINTS;
        }
        if (state.doctor().isPresent()) {
            return KeyMap.DOCTOR_HINTS;
        }
        if (state.agents().popup().isPresent()) {
            return AgentView.agentHints(state, state.agents().popup().get(), width);
        }
        if (state.repoAction().isPresent()) {
            RepoAction action = state.repoAction().get();
            if (action.finished()) {
                return KeyMap.DONE_HINTS;
            }
            if (action instanceof RepoAction.Bulk bulk) {
                Optional<String> tab = bulk.waitingForChecks() || bulk.blockedCount() == 0
                        ? Optional.empty()
                        : Optional.of(bulk.includeBlocked() ? "skip blocked" : "include blocked");
                return KeyMap.bulkHints(bulk.change().enter(), tab);
            }
            return action instanceof RepoAction.Fork ? KeyMap.FORK_HINTS : KeyMap.DELETE_HINTS;
        }
        if (state.upstream().isPresent()) {
            return KeyMap.UPSTREAM_HINTS;
        }
        if (state.sortMenu().isPresent()) {
            return KeyMap.SORT_HINTS;
        }
        if (state.screen() == Screen.FEED && state.feed().choosing().isPresent()) {
            return KeyMap.SOURCE_HINTS;
        }
        if (state.choosingContext()) {
            return KeyMap.DASHBOARD_CONTEXT_HINTS;
        }
        Optional<TextLinks> textLinks = TextLinks.shown(state, width);
        if (textLinks.isPresent()) {
            return textLinksHints(textLinks.get());
        }
        if (state.reader().isPresent()) {
            AppState.Reader reader = state.reader().get();
            if (!state.open().work().detailOpen()) {
                var hints = new ArrayList<>(KeyMap.READER_HINTS);
                if (state.open()
                        .work()
                        .discussion()
                        .flatMap(DiscussionScreen::actionable)
                        .filter(entry -> entry.permissions().react())
                        .isPresent()) hints.add(1, new KeyMap.Hint("+", "react"));
                if (state.open()
                        .work()
                        .discussion()
                        .flatMap(DiscussionScreen::editable)
                        .isPresent()) hints.add(1, new KeyMap.Hint("e", "edit"));
                return withReaderLinks(hints, reader, state.open(), width);
            }
            if (reader.description()) {
                Optional<PullOperation> lock = state.open().work().detail().flatMap(AppView::lockOffer);
                return withReaderLinks(
                        KeyMap.withLock(KeyMap.DESCRIPTION_HINTS, lock, true), reader, state.open(), width);
            }
            List<KeyMap.Hint> hints = reader.comment().inline() ? KeyMap.DIFF_COMMENT_HINTS : KeyMap.COMMENT_HINTS;
            // H on a comment the user may not hide or delete is refused, and so is e on another person's comment:
            // the bar does not offer them
            boolean manage = reader.comment().identified()
                    && PullPopup.Moderate.of(reader.comment()).isPresent();
            boolean editable =
                    PullPopup.Body.editable(reader.comment(), state.picker().login());
            return withReaderLinks(
                    hints.stream()
                            .filter(hint -> manage || !hint.key().equals("H"))
                            .filter(hint -> editable || !hint.key().equals("e"))
                            .toList(),
                    reader,
                    state.open(),
                    width);
        }
        // While a mention or a reference offers choices, Enter, Tab, the arrows and Esc act on them, in every editor
        if (state.completionOffer().filter(Completion.Offer::picking).isPresent()) {
            return KeyMap.COMPLETION_HINTS;
        }
        if (state.savedReplies().isPresent()) {
            return state.savedReplies().get().chosen().isPresent()
                    ? KeyMap.SAVED_REPLY_HINTS
                    : KeyMap.NO_SAVED_REPLY_HINTS;
        }
        if (state.repoPopup().isPresent()) {
            List<KeyMap.Hint> popupHints = switch (state.repoPopup().get()) {
                case RepoPopup.DefaultBranch _ -> KeyMap.CHOICE_HINTS;
                case RepoPopup.PushTarget target ->
                    target.tag().isPresent() && target.chosen().isPresent()
                            ? KeyMap.CONFIRM_HINTS
                            : target.back().isPresent() ? KeyMap.PUSH_TARGET_BACK_HINTS : KeyMap.CHOICE_HINTS;
                case RepoPopup.Stashes stashes ->
                    stashes.diff().isPresent()
                            ? diffHints(width, KeyMap.STASH_DIFF_HINTS, stashes.diff())
                            : listHints(
                                    stashes.list(),
                                    "untracked",
                                    KeyMap.stashHints(
                                            stashes.onNew(), stashes.selected().isPresent()));
                case RepoPopup.Remotes remotes
                when remotes.list().typed().isPresent() && remotes.renamed().isPresent() -> KeyMap.inputHints();
                case RepoPopup.Remotes remotes ->
                    listHints(
                            remotes.list(),
                            "next field",
                            KeyMap.remoteHints(
                                    remotes.selected().isPresent(),
                                    remotes.suggestion().isPresent(),
                                    remotes.selected().map(GitRemote::blocked).orElse(false)));
                case RepoPopup.Worktrees worktrees ->
                    listHints(
                            worktrees.list(),
                            "complete",
                            KeyMap.worktreeHints(
                                    worktrees.selected().isPresent(),
                                    worktrees.list().list().stream()
                                            .anyMatch(worktree ->
                                                    worktree.prunable().isPresent()),
                                    worktrees.marked().size(),
                                    worktrees.pull().isEmpty()));
                case RepoPopup.Stacks stacks -> KeyMap.stacksHints(stacks.closed());
                case RepoPopup.Branches branches ->
                    branches.deletion().isPresent() ? KeyMap.BRANCH_DELETE_HINTS : KeyMap.BRANCH_HINTS;
                case RepoPopup.File file ->
                    file.blaming().isPresent()
                            ? diffHints(
                                    width,
                                    KeyMap.blameHints(
                                            file.blaming().get().diff().isPresent()),
                                    file.blaming().get().diff())
                            : file.back().isPresent()
                                    ? KeyMap.withBack(
                                            file.commit().isPresent()
                                                    ? KeyMap.remoteFileHints(file.laidOut())
                                                    : KeyMap.fileHints(file.laidOut()))
                                    : file.commit().isPresent()
                                            ? KeyMap.remoteFileHints(file.laidOut())
                                            : KeyMap.fileHints(file.laidOut());
                case RepoPopup.FindFile find ->
                    KeyMap.findFileHints(!find.filter().isEmpty());
                case RepoPopup.Search search ->
                    KeyMap.searchHints(search.current(), !search.query().isEmpty());
                case RepoPopup.Changes changes ->
                    diffHints(width, KeyMap.LOCAL_DIFF_HINTS, Optional.of(changes.diff()));
                case RepoPopup.History history ->
                    history.commits().diff().isPresent()
                            ? diffHints(
                                    width,
                                    KeyMap.COMMIT_DIFF_HINTS,
                                    history.commits().diff())
                            : searchHints(
                                    history,
                                    state.open().path().isPresent()
                                            ? KeyMap.withCloneTab(KeyMap.HISTORY_HINTS)
                                            : KeyMap.HISTORY_HINTS);
                case RepoPopup.GitDetails details ->
                    details.typing()
                            ? KeyMap.GIT_CONFIG_TYPING_HINTS
                            : details.onConfig()
                                    ? KeyMap.GIT_CONFIG_HINTS
                                    : details.cloned() ? KeyMap.CLONE_DETAILS_HINTS : KeyMap.GIT_DETAILS_HINTS;
                case RepoPopup.CommitActivity _ -> KeyMap.COMMIT_ACTIVITY_HINTS;
                case RepoPopup.CloneGraph clone ->
                    clone.commits().diff().isPresent()
                            ? diffHints(
                                    width,
                                    KeyMap.COMMIT_DIFF_HINTS,
                                    clone.commits().diff())
                            : clone.picking().isPresent()
                                    ? KeyMap.REF_PICK_HINTS
                                    : searchHints(
                                            clone,
                                            KeyMap.cloneGraphHints(RepoPlan.defaultBranch(state.open())
                                                    .isPresent()));
                case RepoPopup.Compare compare ->
                    compare.commits().diff().isPresent()
                            ? diffHints(
                                    width,
                                    KeyMap.COMMIT_DIFF_HINTS,
                                    compare.commits().diff())
                            : KeyMap.COMPARE_HINTS;
                case RepoPopup.GitHubBranches branches ->
                    branches.pullPick().isPresent()
                            ? KeyMap.pullBranchHints(
                                    branches.pullPick().get().head().isPresent())
                            : branches.comparing().isPresent()
                                    ? KeyMap.COMPARE_PICK_HINTS
                                    : branches.back().isPresent()
                                            ? KeyMap.GITHUB_BRANCH_HINTS
                                            : KeyMap.GITHUB_BRANCH_CLOSE_HINTS;
                case RepoPopup.Tags tags -> {
                    if (tags.running().isPresent()) {
                        yield List.of(new KeyMap.Hint("q", "quit"));
                    }
                    if (tags.pushing().isPresent()
                            || tags.deletion()
                                    .filter(RepoPopup.Tags.Deletion::proposed)
                                    .isPresent()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    if (tags.deletion().isPresent()) {
                        yield KeyMap.BRANCH_DELETE_HINTS;
                    }
                    yield KeyMap.tagHints(
                            tags.onNew(),
                            tags.local()
                                    && tags.selected().filter(Tag::pushable).isPresent(),
                            tags.local() && !tags.targets().isEmpty(),
                            tags.back().isPresent());
                }
                case RepoPopup.Topics topics -> {
                    if (topics.proposed().isPresent()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    if (topics.running().isPresent()) {
                        yield List.of(new KeyMap.Hint("q", "quit"));
                    }
                    yield KeyMap.topicHints(topics.onNew(), topics.selected().isPresent());
                }
                case RepoPopup.Settings settings -> settingsHints(settings);
                case RepoPopup.CommitCompose compose -> {
                    if (compose.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    yield compose.running().isPresent() ? List.of(new KeyMap.Hint("q", "quit")) : KeyMap.COMPOSE_HINTS;
                }
                case RepoPopup.NewTag tag -> {
                    if (tag.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    yield tag.running().isPresent() ? List.of(new KeyMap.Hint("q", "quit")) : KeyMap.NEW_TAG_HINTS;
                }
                case RepoPopup.Rewrite _ -> KeyMap.CONFIRM_HINTS;
                case RepoPopup.Discard _ -> KeyMap.CONFIRM_HINTS;
                case RepoPopup.Commit commit -> {
                    if (commit.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    yield commit.running().isPresent() ? List.of(new KeyMap.Hint("q", "quit")) : KeyMap.COMMIT_HINTS;
                }
                case RepoPopup.NewPull pull -> {
                    if (pull.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    if (pull.running().isPresent()) {
                        yield List.of(new KeyMap.Hint("q", "quit"));
                    }
                    yield pull.writing()
                            ? KeyMap.NEW_PULL_HINTS
                            : List.of(new KeyMap.Hint("esc", "close"), new KeyMap.Hint("q", "quit"));
                }
                case RepoPopup.Workflows _ -> KeyMap.WORKFLOW_HINTS;
                case RepoPopup.Categories _ -> KeyMap.CATEGORY_HINTS;
                case SecurityPopup security -> SecurityView.hints(security);
                case RepoPopup.Run run -> {
                    List<KeyMap.Hint> hints = run.log().isPresent()
                            ? logHints(run.log().get(), asks)
                            : run.stepsShown()
                                    ? KeyMap.RUN_STEP_HINTS
                                    : run.artifacts().cursor().isPresent()
                                            ? KeyMap.RUN_ARTIFACT_HINTS
                                            : KeyMap.RUN_HINTS;
                    // Not offered on an artifact: the key acts on the run, which the row under the cursor is not
                    boolean onRun = run.log().isEmpty()
                            && (run.stepsShown() || run.artifacts().cursor().isEmpty());
                    yield onRun && run.run().cancellable() ? KeyMap.withCancelRun(hints) : hints;
                }
                case RepoPopup.ReleaseBase _ -> KeyMap.COMPARE_PICK_HINTS;
                case RepoPopup.ReleasePage page -> KeyMap.releaseHints(page.onFiles());
                case RepoPopup.Watch watch -> {
                    if (watch.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    if (watch.running().isPresent()) {
                        yield List.of(new KeyMap.Hint("q", "quit"));
                    }
                    yield watch.read() ? KeyMap.WATCH_HINTS : KeyMap.WATCH_LOADING_HINTS;
                }
                case RepoPopup.Rerun rerun -> {
                    if (rerun.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    yield rerun.running().isPresent()
                            ? List.of(new KeyMap.Hint("q", "quit"))
                            : KeyMap.rerunHints(!rerun.choices().isEmpty(), rerun.fromList());
                }
                case RepoPopup.CancelRun cancel -> {
                    if (cancel.proposed()) {
                        yield KeyMap.CANCEL_RUN_HINTS;
                    }
                    yield cancel.running().isPresent()
                            ? List.of(new KeyMap.Hint("q", "quit"))
                            : List.of(
                                    new KeyMap.Hint("o", "browser"),
                                    new KeyMap.Hint("esc", cancel.back().isPresent() ? "back" : "close"),
                                    new KeyMap.Hint("q", "quit"));
                }
                case RepoPopup.ApproveRun approve -> {
                    if (approve.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    yield approve.running().isPresent()
                            ? List.of(new KeyMap.Hint("q", "quit"))
                            : List.of(
                                    new KeyMap.Hint("o", "browser"),
                                    new KeyMap.Hint("esc", "close"),
                                    new KeyMap.Hint("q", "quit"));
                }
                case RepoPopup.Dispatch dispatch -> {
                    if (dispatch.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    if (dispatch.running().isPresent()) {
                        yield List.of(new KeyMap.Hint("q", "quit"));
                    }
                    yield dispatch.writing()
                            ? KeyMap.DISPATCH_HINTS
                            : List.of(new KeyMap.Hint("esc", "close"), new KeyMap.Hint("q", "quit"));
                }
                case RepoPopup.NewIssue issue -> {
                    if (issue.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    if (issue.running().isPresent()) {
                        yield List.of(new KeyMap.Hint("q", "quit"));
                    }
                    if (issue.preview().isPresent()) yield KeyMap.PREVIEW_HINTS;
                    yield issue.draft().isPresent() ? KeyMap.NEW_ISSUE_HINTS : KeyMap.TEMPLATE_HINTS;
                }
            };
            return withTextLinks(popupHints, state, width);
        }
        if (state.detailPopup().isPresent()) {
            return switch (state.detailPopup().get()) {
                case PullPopup.Title _ -> KeyMap.TITLE_HINTS;
                case PullPopup.Body _ -> KeyMap.BODY_HINTS;
                case PullPopup.Compose compose when compose.previewing() -> KeyMap.PREVIEW_HINTS;
                case PullPopup.Compose _ -> KeyMap.COMMENT_COMPOSE_HINTS;
                case PullPopup.ReviewCompose compose -> {
                    if (compose.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    if (compose.running().isPresent()) {
                        yield List.of(new KeyMap.Hint("q", "quit"));
                    }
                    yield compose.reviewable() ? KeyMap.REVIEW_COMPOSE_HINTS : KeyMap.REVIEW_REPLY_HINTS;
                }
                case PullPopup.Review review -> {
                    if (review.proposed()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    yield review.running().isPresent() ? List.of(new KeyMap.Hint("q", "quit")) : KeyMap.REVIEW_HINTS;
                }
                case PullPopup.Labels labels -> {
                    if (labels.proposed().isPresent()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    if (labels.running().isPresent()) {
                        yield List.of(new KeyMap.Hint("q", "quit"));
                    }
                    yield labels.editsRepository()
                            ? KeyMap.labelHints(
                                    labels.typing(),
                                    labels.onNew(),
                                    labels.selected().isPresent(),
                                    !labels.filter().isEmpty())
                            : labels.findable() ? KeyMap.loginHints(labels) : KeyMap.LABEL_HINTS;
                }
                case PullPopup.Diff diff ->
                    diffHints(
                            width,
                            asks ? KeyMap.AGENT_DIFF_HINTS : KeyMap.DIFF_HINTS,
                            Optional.of(diff),
                            AgentTarget.thread(state, width).isPresent());
                case PullPopup.Links _ -> KeyMap.LINKS_HINTS;
                case PullPopup.Stack _ -> KeyMap.STACK_HINTS;
                case PullPopup.StackMerge merge -> merge.confirming() ? KeyMap.CONFIRM_HINTS : KeyMap.STACK_MERGE_HINTS;
                case PullPopup.Commits commits ->
                    commits.diff().isPresent()
                            ? diffHints(
                                    width,
                                    KeyMap.COMMIT_DIFF_HINTS,
                                    commits.diff(),
                                    AgentTarget.thread(state, width).isPresent())
                            : KeyMap.COMMITS_HINTS;
                case PullPopup.Merge _ -> KeyMap.MERGE_HINTS;
                case PullPopup.CleanUp cleanUp -> KeyMap.cleanUpHints(cleanUp);
                case PullPopup.Base _ -> KeyMap.BASE_PICK_HINTS;
                case PullPopup.LinkBranch branch ->
                    branch.picking().isPresent() ? KeyMap.BRANCH_BASE_HINTS : KeyMap.LINK_BRANCH_HINTS;
                case PullPopup.Transfer transfer ->
                    transfer.filter().isEmpty()
                            ? KeyMap.BASE_PICK_HINTS
                            : List.of(
                                    new KeyMap.Hint("enter", "propose"),
                                    new KeyMap.Hint("↑↓", "choose"),
                                    new KeyMap.Hint("esc", "clear filter"));
                case PullPopup.Moderate _ -> KeyMap.MODERATE_HINTS;
                case PullPopup.React _ -> KeyMap.REACT_HINTS;
                case PullPopup.Copilot _ -> KeyMap.COPILOT_HINTS;
                case PullPopup.Update _ -> KeyMap.UPDATE_HINTS;
                case PullPopup.Lock _ -> KeyMap.LOCK_HINTS;
                case PullPopup.Relations relations ->
                    relations
                            .add()
                            .map(add -> add.switchable() ? KeyMap.RELATION_ADD_HINTS : KeyMap.CLOSING_ADD_HINTS)
                            .orElse(KeyMap.RELATIONS_HINTS);
                case PullPopup.Checks checks -> {
                    if (checks.log().isPresent()) {
                        yield logHints(checks.log().get(), asks);
                    }
                    Optional<PullScreen> pull = state.open().work().pull();
                    if (pull.flatMap(PullScreen::proposed).isPresent()) {
                        yield KeyMap.CONFIRM_HINTS;
                    }
                    yield KeyMap.checksHints(pull.flatMap(PullScreen::checks)
                            .flatMap(PullDetail.Checks::approval)
                            .isPresent());
                }
            };
        }
        if (state.bulkLabels().isPresent()) {
            return KeyMap.LABEL_HINTS;
        }
        if (state.screen() == Screen.SEARCH) {
            if (state.filtering())
                return List.of(
                        new KeyMap.Hint("enter", "search GitHub"),
                        new KeyMap.Hint("tab", "complete"),
                        new KeyMap.Hint(
                                "esc",
                                state.searchLeaves()
                                        ? "back to " + state.open().repo().name()
                                        : "cancel"));
            CodeSearch code = state.search().code();
            Dashboard.Bulk bulk = state.search().bulk();
            if (!code.shown() && bulk.proposed().isPresent()) {
                return bulkConfirmHints(bulk.proposed().get());
            }
            List<KeyMap.Hint> keys = new ArrayList<>();
            keys.add(new KeyMap.Hint("/", "query"));
            boolean found = code.shown()
                    ? code.selected().isPresent()
                    : state.search().selected().isPresent();
            if (found) {
                keys.add(new KeyMap.Hint("enter", "open"));
                if (!code.shown()) {
                    keys.addAll(KeyMap.searchChangeHints(!bulk.marked().isEmpty()));
                }
                keys.add(new KeyMap.Hint("g", "repository"));
            }
            keys.add(new KeyMap.Hint("c", code.shown() ? "issues" : "code"));
            boolean searched = !state.search().sent().isEmpty();
            if (searched) {
                keys.add(new KeyMap.Hint("r", "refresh"));
            }
            if (state.searchHoldsEscape()) {
                keys.add(new KeyMap.Hint("esc", bulk.marked().isEmpty() ? "dismiss" : "clear marks"));
            } else if (state.searchOverRepository()) {
                keys.add(new KeyMap.Hint("esc", "back to " + state.open().repo().name()));
            } else if (searched) {
                keys.add(new KeyMap.Hint("esc", "clear"));
            }
            keys.add(new KeyMap.Hint("tab", "inbox"));
            if (found) {
                keys.add(new KeyMap.Hint("o", "browser"));
                keys.add(new KeyMap.Hint("↑↓", "pick"));
            }
            keys.add(new KeyMap.Hint("?", "help"));
            keys.add(new KeyMap.Hint("q", "quit"));
            return keys;
        }
        if (state.screen() == Screen.DASHBOARD) {
            Dashboard dashboard = state.dashboard();
            if (dashboard.typing()) {
                return KeyMap.FILTER_HINTS;
            }
            Dashboard.Bulk bulk = dashboard.bulk();
            if (bulk.proposed().isPresent()) {
                return bulkConfirmHints(bulk.proposed().get());
            }
            return clearsFilter(
                    dashboard.filter(dashboard.focus()).active() && !bulk.escapable(),
                    KeyMap.withRepository(
                            KeyMap.dashboardHints(
                                    !bulk.marked().isEmpty(),
                                    bulk.proposed().isPresent(),
                                    dashboard.focus() == Dashboard.Group.ASSIGNED,
                                    dashboard.filter(dashboard.focus()).hideStale(),
                                    dashboard.focus() == Dashboard.Group.REVIEWED),
                            dashboard.selected().isPresent()));
        }
        if (state.screen() == Screen.AGENTS) {
            return AgentView.screenHints(state, width);
        }
        if (state.screen() == Screen.INBOX) {
            Inbox inbox = state.inbox();
            if (inbox.typing()) {
                return KeyMap.FILTER_HINTS;
            }
            if (inbox.triage().proposed().isPresent()) {
                return KeyMap.CONFIRM_HINTS;
            }
            return clearsFilter(
                    inbox.filter().active() && !inbox.triage().escapable(),
                    KeyMap.withRepository(
                            KeyMap.inboxHints(
                                    !inbox.triage().marked().isEmpty(),
                                    inbox.selected().map(Notification::openable).orElse(true),
                                    inbox.unreadOnly(),
                                    inbox.triage().escapable()),
                            inbox.selected().isPresent()));
        }
        if (state.screen() == Screen.FEED) {
            Feed feed = state.feed();
            if (feed.typing()) {
                return KeyMap.FILTER_HINTS;
            }
            List<KeyMap.Hint> hints = KeyMap.feedHints(
                    feed.selected()
                            .map(group -> group.newest().subject())
                            .filter(subject -> !(subject instanceof FeedEvent.Subject.Deleted
                                    || subject instanceof FeedEvent.Subject.Page))
                            .isPresent(),
                    feed.note().isPresent(),
                    feed.filter().active());
            // A over a repository's overview: Esc goes back to it, once the note and the filter are cleared
            boolean leaves = feed.note().isEmpty() && !feed.filter().active();
            hints = KeyMap.withRepository(hints, feed.selected().isPresent());
            hints = KeyMap.withFeedSources(hints, leaves && state.home() != Screen.FEED && state.open() != null);
            return leaves ? backToProfile(state, hints) : hints;
        }
        if (state.screen() == Screen.REPOSITORY) {
            AppState.OpenRepo open = state.open();
            if (open.work().pull().isPresent()) {
                PullScreen pull = open.work().pull().get();
                boolean checkOut = pull.proposed().isEmpty()
                        && pull.running().isEmpty()
                        && pull.head()
                                .filter(head ->
                                        RepoPlan.checkOutRefusal(open, head).isEmpty())
                                .isPresent();
                // B where the pull request may move onto another base: open, in no stack, no line comment kept
                boolean base = pull.proposed().isEmpty()
                        && pull.running().isEmpty()
                        && pull.pending().isEmpty()
                        && PullPlan.refusal(pull.detail(), PullOperation.CHANGE_BASE)
                                .isEmpty();
                List<KeyMap.Hint> hints = KeyMap.withCheckOut(
                        KeyMap.withBase(pullHints(pull, state.picker().login(), onSession(state, pull)), base),
                        checkOut);
                // Y once the work is over: its worktree is what the merge or the close left behind
                hints = KeyMap.withWorktree(
                        hints,
                        pull.proposed().isEmpty()
                                && pull.running().isEmpty()
                                && pull.head()
                                        .filter(head -> head.state() != WorkItem.State.OPEN)
                                        .isPresent()
                                && RepoPlan.pullWorktreesRefusal(open, pull.number())
                                        .isEmpty());
                return backHome(state.home(), withAnswerBack(asks ? KeyMap.withAgent(hints) : hints, open.work()));
            }
            if (open.work().issue().isPresent()) {
                List<KeyMap.Hint> hints = issueHints(
                        open.work().issue().get(),
                        state.picker().login(),
                        onSession(state, open.work().issue().get()));
                return backHome(state.home(), withAnswerBack(asks ? KeyMap.withAgent(hints) : hints, open.work()));
            }
            if (open.work().discussion().isPresent()) {
                var discussion = open.work().discussion().get();
                var hints = KeyMap.discussionHints(discussion);
                if (discussion.row().isEmpty() && !discussion.edit().active()) {
                    if (open.work().conversation().isPresent())
                        return KeyMap.withLinked(hints, false, Optional.of("the answer"));
                    String back = open.work()
                            .returnRepo()
                            .map(AppView::returnLabel)
                            .orElse(state.home() == Screen.INBOX ? "inbox" : "feed");
                    return hints.stream()
                            .map(h -> h.key().equals("esc") ? new KeyMap.Hint("esc", "back to " + back) : h)
                            .toList();
                }
                return hints;
            }
            if (state.agentsTab().isPresent()) {
                return KeyMap.onAgentsTab(
                        AgentView.screenHints(state, width, leavesTo(state)),
                        Section.AGENTS.next(Section.shown(open.info())));
            }
            if (open.proposed().isPresent()) {
                return KeyMap.CONFIRM_HINTS;
            }
            if (open.work().bulk().proposed().isPresent()) {
                return bulkConfirmHints(open.work().bulk().proposed().get());
            }
            if (state.filtering()) {
                if (searchable(open.work())) {
                    return KeyMap.SEARCH_HINTS;
                }
                return KeyMap.FILTER_HINTS;
            }
            if (open.work().section() == Section.OVERVIEW && readmeFocused(open, width)) {
                return withTextLinks(asks ? KeyMap.withAgent(KeyMap.README_HINTS) : KeyMap.README_HINTS, state, width);
            }
            RepoPlan plan = RepoPlan.of(open);
            List<KeyMap.Hint> hints = KeyMap.repositoryTabHints(
                    open.work().section(),
                    plan.update().map(RepoPlan.Offer::operation),
                    plan.cloneOffer().isPresent(),
                    plan.syncFork().isPresent(),
                    leavesTo(state),
                    open.work().pane().map(pane -> pane.filter().hideStale()).orElse(true),
                    open.info()
                            .filter(RepoInfo.Details.class::isInstance)
                            .map(info -> !((RepoInfo.Details) info).upstreams().isEmpty())
                            .orElse(false),
                    open.path().isPresent() && !open.work().files().isEmpty(),
                    switch (open.work().section()) {
                        case ISSUES -> open.work().closedIssues();
                        case DISCUSSIONS -> open.work().discussions().scope().closed();
                        default -> open.work().closedPulls();
                    },
                    RepoPlan.reset(open).isPresent(),
                    // The picker opens with changes too: a new branch takes them along. Without a clone, b lists
                    // GitHub's branches
                    open.path().isPresent()
                            ? RepoPlan.createBranchRefusal(open).isEmpty()
                            : RepoPlan.defaultBranch(open).isPresent(),
                    RepoPlan.deleteCloneOffer(open, state.picker())
                            .map(_ -> "delete clone")
                            .or(() -> RepoPlan.deleteForkRefusal(
                                                    open, state.picker().login())
                                            .isEmpty()
                                    ? Optional.of("delete fork")
                                    : Optional.empty()),
                    open.work().bulk().holdsEscape(),
                    RepoPlan.gitSteps(
                            open,
                            open.work()
                                    .files()
                                    .markedAmong(open.git()
                                            .map(git -> git.files().keySet())
                                            .orElse(Set.of()))
                                    .size()),
                    RepoPlan.defaultBranch(open).isPresent(),
                    Section.shown(open.info()));
            if (open.work().section() == Section.OVERVIEW) {
                if (RepoPlan.forkable(open, state.picker().login())) {
                    hints = KeyMap.withFork(hints);
                }
                Optional<RepoPlan.Offer> star = RepoPlan.starOffer(open);
                if (star.isPresent()) {
                    hints = KeyMap.withStar(hints, star.get().operation() == RepoOperation.UNSTAR);
                }
            }
            // Below WIDE there is no tile: R still opens the viewer, but the narrow bar keeps its room for other keys
            if (open.work().section() == Section.OVERVIEW
                    && width >= WIDE
                    && open.work().readme().readme().isPresent()) {
                hints = KeyMap.withReadme(hints);
            }
            if ((open.work().section() == Section.ISSUES || open.work().section() == Section.PULLS)
                    && open.work()
                            .pane()
                            .flatMap(Pane::selected)
                            .filter(item -> !state.agents().sessions(item).isEmpty()
                                    || !state.agents()
                                            .cloudTasks(new ItemRef(item.repo(), item.number()), List.of())
                                            .isEmpty())
                            .isPresent()) {
                hints = KeyMap.withSession(hints);
            }
            boolean clearsFirst = open.work().onItemList() && open.work().bulk().holdsEscape();
            if (!clearsFirst && open.work().filter().filter(ListFilter::active).isPresent()) {
                hints = KeyMap.withEscape(hints, "clear filter");
            } else if (open.work().section() == Section.ACTIONS
                    && open.work().actions().workflow().isPresent()) {
                hints = KeyMap.withEscape(hints, "all workflows");
            }
            if (open.work().section() == Section.DISCUSSIONS) {
                hints = DiscussionView.escape(open.work().discussions(), hints);
            }
            if (asks) {
                hints = KeyMap.withAgentOnTab(hints, open.work().section());
            }
            if (open.work().section() == Section.ACTIONS
                    && open.work()
                            .actions()
                            .selected()
                            .filter(WorkflowRun::cancellable)
                            .isPresent()) {
                hints = KeyMap.withCancelRun(hints);
            }
            return open.work().section() == Section.ACTIONS
                            && open.work()
                                    .actions()
                                    .selected()
                                    .filter(WorkflowRun::awaitsApproval)
                                    .isPresent()
                    ? KeyMap.withApproveRun(hints)
                    : hints;
        }
        PickerState picker = state.picker();
        if (picker.context().open()) {
            return KeyMap.CONTEXT_HINTS;
        }
        if (picker.filtering()) {
            return picker.wantsSearch() ? KeyMap.SEARCH_HINTS : KeyMap.FILTER_HINTS;
        }
        Optional<Entry> selected = picker.selected();
        boolean fork = selected.map(entry -> entry.flags().fork()).orElse(false);
        boolean mine = selected.flatMap(entry -> picker.login().map(entry.repo().owner()::equalsIgnoreCase))
                .orElse(false);
        boolean known = picker.login().isPresent();
        List<KeyMap.Hint> changes = new ArrayList<>();
        Map<ListPlan.Key, String> keys = new LinkedHashMap<>();
        keys.put(ListPlan.Key.SYNC, "s");
        keys.put(ListPlan.Key.DELETE, "x");
        keys.put(ListPlan.Key.ARCHIVE, "a");
        keys.put(ListPlan.Key.VISIBILITY, "v");
        keys.put(ListPlan.Key.STAR, "*");
        keys.forEach((key, letter) -> ListPlan.offer(picker, key)
                .ifPresent(plan -> changes.add(new KeyMap.Hint(
                        letter, plan.change().label(plan.targets().size())))));
        List<KeyMap.Hint> hints =
                KeyMap.pickerHints(fork, selected.isPresent() && known && !mine, selected.isPresent(), changes);
        return picker.filter().isEmpty() ? backToProfile(state, hints) : clearsFilter(true, hints);
    }

    /** {@code hints} of a home screen with Esc, which clears its filter before anything else, after Enter. */
    private static List<KeyMap.Hint> clearsFilter(boolean filtered, List<KeyMap.Hint> hints) {
        if (!filtered) {
            return hints;
        }
        List<KeyMap.Hint> next = new ArrayList<>(hints);
        int enter = next.stream().map(KeyMap.Hint::key).toList().indexOf("enter");
        next.add(enter + 1, new KeyMap.Hint("esc", "clear filter"));
        return List.copyOf(next);
    }

    /** {@code hints} of a screen a profile opened, where Esc goes back to it. */
    private static List<KeyMap.Hint> backToProfile(AppState state, List<KeyMap.Hint> hints) {
        if (state.profileBack().isEmpty()) {
            return hints;
        }
        List<KeyMap.Hint> next = new ArrayList<>(hints);
        next.addFirst(new KeyMap.Hint("esc", "back to @" + state.profileBack()));
        return List.copyOf(next);
    }

    /** Where Esc goes from a tab of the open repository, as its hint names it. */
    private static String leavesTo(AppState state) {
        Optional<AppState.OpenRepo> left = state.open().work().returnRepo();
        if (left.isPresent()) {
            return returnLabel(left.get());
        }
        if (!state.profileBack().isEmpty()) {
            return "@" + state.profileBack();
        }
        return switch (state.home()) {
            case DASHBOARD -> "dashboard";
            case INBOX -> "inbox";
            case SEARCH -> "search";
            case FEED -> "feed";
            case PICKER, REPOSITORY -> "repos";
            case PROFILE -> "profile";
            case AGENTS -> "agents";
        };
    }

    /** The hints of an item opened from the inbox or the feed name that screen after Esc. */
    private static List<KeyMap.Hint> backHome(Screen home, List<KeyMap.Hint> hints) {
        return switch (home) {
            case INBOX -> KeyMap.backTo("inbox", hints);
            case SEARCH -> KeyMap.backTo("search", hints);
            case FEED -> KeyMap.backTo("feed", hints);
            case PROFILE -> KeyMap.backTo("profile", hints);
            case AGENTS -> KeyMap.backTo("agents", hints);
            case DASHBOARD, PICKER, REPOSITORY -> hints;
        };
    }

    /** {@code narrow} is what a terminal under {@link #NARROW} columns shows: the symbol alone, one column, so the keys keep their room. */
    private record StatusLabel(String text, String narrow, Style style) {

        StatusLabel(String text, Style style) {
            this(text, text, style);
        }

        String at(int width) {
            return width < NARROW ? narrow : text;
        }
    }

    /** Under this width, the read state on the status bar shrinks to its symbol. */
    private static final int NARROW = 80;

    private Element statusLabel(AppState state, int width) {
        StatusLabel label = statusLabelOf(state);
        String shown = label.at(width);
        Optional<StatusLabel> count = agentCount(state);
        Element read = shown.isEmpty()
                ? text(" ").length(1)
                : text(shown).style(label.style()).right().length(CharWidth.of(shown));
        if (count.isEmpty()) {
            return read;
        }
        String counted = count.get().at(width);
        Element agents = text(counted).style(count.get().style()).length(CharWidth.of(counted));
        return row(agents, read).length(CharWidth.of(counted) + (shown.isEmpty() ? 1 : CharWidth.of(shown)));
    }

    private int statusLabelWidth(AppState state, int width) {
        String text = statusLabelOf(state).at(width);
        int count =
                agentCount(state).map(label -> CharWidth.of(label.at(width))).orElse(0);
        return count + (text.isEmpty() ? 1 : CharWidth.of(text));
    }

    /**
     * The runs that go, on the status bar of every screen: {@code ⋯ 2 agents · 1 needs you}. Nothing once none goes:
     * an end is announced on the row above instead.
     */
    private Optional<StatusLabel> agentCount(AppState state) {
        AgentState agents = state.agents();
        long running = agents.running();
        // The agents screen counts them in its title: the keys keep the room
        if (running == 0 || state.screen() == Screen.AGENTS) {
            return Optional.empty();
        }
        long needing = agents.needingYou();
        String wide = "⋯ " + plural(String.valueOf(running), "agent")
                + (needing == 0 ? "" : " · " + needing + " needs you") + "  ";
        String narrow = "⋯" + running + (needing == 0 ? "" : " ?" + needing) + " ";
        return Optional.of(new StatusLabel(
                wide,
                narrow,
                needing == 0 ? theme.label() : Style.EMPTY.fg(theme.warning()).bold()));
    }

    private StatusLabel statusLabelOf(AppState state) {
        if (state.profile() != null) return new StatusLabel("", Style.EMPTY);
        if (state.screen() == Screen.AGENTS || state.screen() == Screen.SEARCH) {
            return new StatusLabel("", Style.EMPTY);
        }
        if (state.screen() == Screen.INBOX) {
            Inbox inbox = state.inbox();
            return readLabel(inbox.loading(), inbox.doneAt(), inbox.failure().isPresent() || inbox.signIn());
        }
        if (state.screen() == Screen.FEED) {
            Feed feed = state.feed();
            return readLabel(feed.loading(), feed.doneAt(), feed.failure().isPresent() || feed.signIn());
        }
        if (state.screen() == Screen.DASHBOARD) {
            Dashboard dashboard = state.dashboard();
            boolean failed = Arrays.stream(Dashboard.Group.values())
                    .map(dashboard::items)
                    .anyMatch(AppView::unanswered);
            return readLabel(dashboard.progress().busy(), dashboard.progress().doneAt(), failed);
        }
        if (state.screen() == Screen.REPOSITORY) {
            AppState.OpenRepo open = state.open();
            if (open.work().pull().isPresent()) {
                PullScreen pull = open.work().pull().get();
                boolean failed = !pull.failures().isEmpty()
                        || pull.checks().flatMap(PullDetail.Checks::failure).isPresent();
                return readLabel(pull.busy(), pull.updatedAt(), failed);
            }
            if (open.work().issue().isPresent()) {
                IssueScreen issue = open.work().issue().get();
                return readLabel(
                        issue.busy(), issue.updatedAt(), !issue.failures().isEmpty());
            }
            boolean failed = unanswered(open.work().pulls().items())
                    || unanswered(open.work().issues().items());
            return readLabel(open.progress().busy(), open.progress().doneAt(), failed);
        }
        PickerState picker = state.picker();
        String label;
        Style style;
        if (!picker.scanned() || picker.remote().isEmpty()) {
            label = "⋯ loading ";
            style = theme.label();
        } else {
            switch (picker.remote().get()) {
                case RepoListing.Partial partial -> {
                    label = "⋯ " + partial.repos().size() + " repos ";
                    style = theme.label();
                }
                case RepoListing.Listed listed -> {
                    label = "✓ " + listed.repos().size() + " repos ";
                    style = Style.EMPTY.fg(theme.success());
                }
                case RepoListing.NoToken _ -> {
                    label = "! no token ";
                    style = Style.EMPTY.fg(theme.warning());
                }
                case RepoListing.Rejected _ -> {
                    label = "✗ token rejected ";
                    style = Style.EMPTY.fg(theme.error());
                }
                case RepoListing.Failed _ -> {
                    label = "✗ offline or error ";
                    style = Style.EMPTY.fg(theme.error());
                }
                case RepoListing.Owners _ -> {
                    label = "⋯ loading ";
                    style = theme.label();
                }
                case RepoListing.Skipped _ -> {
                    label = "local ";
                    style = theme.label();
                }
            }
        }
        return new StatusLabel(label, style);
    }

    /**
     * Whether the last read of the screen is running, done, or done without GitHub's answer for some part: the answer
     * to "did r do anything?".
     */
    private StatusLabel readLabel(boolean busy, Optional<Instant> doneAt, boolean failed) {
        if (busy) {
            return new StatusLabel(doneAt.isPresent() ? "⋯ refreshing " : "⋯ loading ", "⋯", theme.label());
        }
        if (doneAt.isEmpty()) {
            return new StatusLabel("", Style.EMPTY);
        }
        if (failed) {
            return new StatusLabel("✗ not updated ", "✗", Style.EMPTY.fg(theme.error()));
        }
        String at = UPDATED_AT.withZone(clock.getZone()).format(doneAt.get());
        return new StatusLabel("✓ " + at + " ", "✓", Style.EMPTY.fg(theme.success()));
    }

    /** A list GitHub did not answer: a failure, no sign in, or a saved copy it could not replace. */
    private static boolean unanswered(Items items) {
        return switch (items) {
            case Items.Ready ready -> ready.notice().isPresent();
            case Items.Loading _ -> false;
            case Items.NeedsSignIn _ -> true;
            case Items.Failed _ -> true;
        };
    }

    // Overlays

    private Element scopeDialog(PickerState picker, int height) {
        Context context = picker.context();
        List<Element> rows = new ArrayList<>();
        if (context.confirmEverything()) {
            rows.add(lineElement(line("Load every repository you can reach?", Style.EMPTY.bold())));
            rows.add(lineElement(
                    line("It can take a minute or more for a large account.", Style.EMPTY.fg(theme.warning()))));
            rows.add(lineElement(line("enter load everything · esc cancel", theme.label())));
        } else {
            rows.add(lineElement(Line.from(
                    Span.styled("login  ", theme.label()),
                    Span.styled(
                            typedText(context.slug(), true, CONTEXT_DIALOG_WIDTH - 12),
                            Style.EMPTY.fg(theme.accent()).bold()))));
            if (!context.error().isEmpty()) {
                rows.add(lineElement(line(context.error(), Style.EMPTY.fg(theme.error()))));
            }
            rows.add(lineElement(Line.empty()));
            List<RepoScope> options = picker.options();
            int room = Math.max(1, height - DIALOG_CHROME_ROWS - 1);
            int start = windowStart(options.size(), context.cursor(), room);
            for (int index = start; index < Math.min(options.size(), start + room); index++) {
                boolean selected = index == context.cursor();
                rows.add(lineElement(selectable(
                        List.of(marker(selected), Span.raw(optionLabel(options.get(index), picker))), selected, 52)));
            }
            rows.add(lineElement(line("enter load · esc close", theme.label())));
        }
        return popup(" Change scope ", rows).width(56).length(rows.size() + 2);
    }

    /**
     * A fork's name in the popup: the user's own and their organisations' stand out in the accent colour, bold so that
     * they still do without colour.
     */
    private Span forkName(RepoRef fork, Optional<String> login, List<String> organisations) {
        return ForkOwner.of(fork, login, organisations) == ForkOwner.OTHER
                ? Span.raw(fork.fullName())
                : Span.styled(fork.fullName(), Style.EMPTY.fg(theme.accent()).bold());
    }

    /** The forks or upstreams the popup shows at once, below its title and above its hint. */
    static int upstreamRows(int height) {
        return Math.max(1, height - DIALOG_CHROME_ROWS - 2);
    }

    private static final int UPSTREAM_DIALOG_WIDTH = 56;
    private static final int FORKS_DIALOG_MIN_WIDTH = 40;

    /** As wide as the title or the longest fork with its marker needs, within the terminal. */
    private static int forksDialogWidth(AppState.Upstream upstream, String title, int terminalWidth) {
        int longest = upstream.options().stream()
                .mapToInt(fork -> fork.fullName().length() + 2)
                .max()
                .orElse(0);
        int wanted = Math.max(
                        Math.max(title.length(), longest),
                        upstream.note().map(String::length).orElse(0))
                + 4;
        return Math.max(FORKS_DIALOG_MIN_WIDTH, Math.min(wanted, terminalWidth - 4));
    }

    /**
     * The upstream or fork popup. The forks scroll with the cursor when they do not fit the terminal: there are at most
     * 50 of them.
     */
    private Element upstreamDialog(
            AppState.Upstream upstream,
            Optional<String> login,
            List<String> organisations,
            int terminalWidth,
            int height) {
        List<Element> rows = new ArrayList<>();
        boolean forks = upstream.kind() == AppState.Upstream.Kind.FORK;
        String title = (forks ? "Forks of " : "Fork ") + upstream.fork().fullName();
        if (forks && !upstream.options().isEmpty()) {
            title += " · " + upstream.options().size();
        }
        int width = forks ? forksDialogWidth(upstream, title, terminalWidth) : UPSTREAM_DIALOG_WIDTH;
        rows.add(lineElement(line(title, theme.label())));
        if (upstream.loading()) {
            rows.add(lineElement(
                    line(forks ? "⋯ Asking GitHub for the forks" : "⋯ Asking GitHub for the upstream", theme.label())));
        } else if (upstream.note().isPresent()) {
            rows.add(lineElement(failure(upstream.note().get())));
        } else {
            List<RepoRef> options = upstream.options();
            int room = upstreamRows(height);
            int start = windowStart(options.size(), upstream.cursor(), room);
            for (int index = start; index < Math.min(options.size(), start + room); index++) {
                boolean selected = index == upstream.cursor();
                RepoRef option = options.get(index);
                List<Span> spans = forks
                        ? List.of(marker(selected), forkName(option, login, organisations))
                        : List.of(
                                marker(selected),
                                Span.styled(index == 0 ? "parent  " : "source  ", theme.label()),
                                Span.raw(option.fullName()));
                rows.add(lineElement(selectable(spans, selected, width - 4)));
            }
        }
        rows.add(lineElement(
                line(upstream.options().isEmpty() ? "esc close" : "enter open · esc close", theme.label())));
        return popup(forks ? " Forks " : " Upstream ", rows).width(width).length(rows.size() + 2);
    }

    /** The orders of the list in view: the cursor's is highlighted, the current one ticked, the default named. */
    private Element sortDialog(AppState.SortMenu menu, int height) {
        List<Element> rows = new ArrayList<>();
        List<String> options = menu.options();
        int room = Math.max(1, height - DIALOG_CHROME_ROWS - 1);
        int start = windowStart(options.size(), menu.cursor(), room);
        for (int index = start; index < Math.min(options.size(), start + room); index++) {
            boolean selected = index == menu.cursor();
            List<Span> spans = new ArrayList<>();
            spans.add(marker(selected));
            spans.add(Span.raw(options.get(index)));
            if (index == 0) {
                spans.add(Span.styled(" (default)", theme.label()));
            }
            if (index == menu.current()) {
                spans.add(Span.styled(" ✓", Style.EMPTY.fg(theme.accent()).bold()));
            }
            rows.add(lineElement(selectable(spans, selected, SORT_DIALOG_WIDTH - 4)));
        }
        rows.add(lineElement(line("enter sort · esc close", theme.label())));
        return popup(" Sort by ", rows).width(SORT_DIALOG_WIDTH).length(rows.size() + 2);
    }

    /**
     * The sources {@code c} lists: the cursor is highlighted, the source shown ticked, and the list scrolls to keep the
     * cursor in view.
     */
    private Element sourceDialog(Feed feed, List<String> organisations, int height) {
        List<FeedSource> sources = Feed.choices(feed.source(), organisations);
        int cursor = feed.choosing().orElse(0);
        List<Element> rows = new ArrayList<>();
        int room = Math.max(1, height - DIALOG_CHROME_ROWS - 1);
        int start = windowStart(sources.size(), cursor, room);
        for (int index = start; index < Math.min(sources.size(), start + room); index++) {
            boolean selected = index == cursor;
            List<Span> spans = new ArrayList<>();
            spans.add(marker(selected));
            spans.add(Span.raw(sourceLabel(sources.get(index))));
            if (sources.get(index).equals(feed.source())) {
                spans.add(Span.styled(" ✓", Style.EMPTY.fg(theme.accent()).bold()));
            }
            rows.add(lineElement(selectable(spans, selected, SORT_DIALOG_WIDTH - 4)));
        }
        rows.add(lineElement(line("enter show · esc close", theme.label())));
        return popup(" Source ", rows).width(SORT_DIALOG_WIDTH).length(rows.size() + 2);
    }

    private static final int CONTEXT_DIALOG_WIDTH = 50;

    /**
     * Whose repositories the dashboard lists: a login to type, then the options, the one shown ticked. While a login is
     * typed Enter takes it, so no option is highlighted.
     */
    private Element contextDialog(AppState state, int height) {
        DashboardContext context = state.dashboard().context();
        DashboardContext.Chooser chooser = context.chooser().orElseThrow();
        Optional<String> login = state.picker().login();
        List<Optional<String>> options = context.options(login, state.picker().organisations());
        int inner = CONTEXT_DIALOG_WIDTH - 4;
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(Line.from(
                Span.styled("  login  ", theme.label()),
                Span.styled(
                        typedText(chooser.login(), true, inner - 10),
                        Style.EMPTY.fg(theme.accent()).bold()))));
        if (!chooser.error().isEmpty()) {
            rows.add(lineElement(line("  " + chooser.error(), Style.EMPTY.fg(theme.error()))));
        }
        rows.add(lineElement(Line.empty()));
        int cursor = chooser.index(options);
        int room = Math.max(1, height - DIALOG_CHROME_ROWS - 1);
        int start = windowStart(options.size(), cursor, room);
        for (int index = start; index < Math.min(options.size(), start + room); index++) {
            Optional<String> option = options.get(index);
            boolean selected = index == cursor && chooser.login().isEmpty();
            List<Span> spans = new ArrayList<>();
            spans.add(marker(selected));
            spans.add(Span.raw(option.orElse("Everything")));
            if (option.isPresent() && option.equals(login)) {
                spans.add(Span.styled(" (you)", theme.label()));
            }
            if (context.shows(option)) {
                spans.add(Span.styled(" ✓", Style.EMPTY.fg(theme.accent()).bold()));
            }
            rows.add(lineElement(selectable(spans, selected, inner)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(chooseKeys("choose", "show", "close")));
        return popup(" Context ", rows).width(CONTEXT_DIALOG_WIDTH).length(rows.size() + 2);
    }

    private static String sourceLabel(FeedSource source) {
        return switch (source) {
            case FeedSource.Received _ -> "What you follow";
            case FeedSource.Mine _ -> "Your activity";
            case FeedSource.Repository repository -> repository.repo().fullName();
            case FeedSource.PublicProfile p -> p.label();
            case FeedSource.Organisation organisation -> organisation.login();
        };
    }

    /** The fork or delete popup: what will change, the choice or the name to type, then what GitHub answered. */
    private Element repoActionDialog(RepoAction action, int width, int height) {
        if (action instanceof RepoAction.Bulk bulk) {
            return bulkDialog(bulk, width, height);
        }
        List<Element> rows = new ArrayList<>();
        String title;
        switch (action) {
            case RepoAction.Fork fork -> {
                title = " Fork ";
                rows.add(lineElement(Line.from(
                        quiet("Fork "),
                        Span.styled(fork.repo().fullName(), referenceStyle().bold()),
                        quiet(" into"))));
                for (int index = 0; index < fork.targets().size(); index++) {
                    boolean selected = index == fork.cursor();
                    String target = fork.targets().get(index);
                    rows.add(lineElement(selectable(
                            List.of(
                                    marker(selected),
                                    Span.styled(target + "/" + fork.repo().name(), referenceStyle()),
                                    quiet(index == 0 ? "  personal" : "  organisation")),
                            selected,
                            52)));
                }
                if (fork.running().isPresent()) {
                    rows.add(lineElement(pending("Checking " + fork.target() + " has no copy yet, then forking")));
                } else if (fork.outcome().isEmpty()) {
                    rows.add(lineElement(line("Refused when the destination already has it.", theme.label())));
                }
            }
            case RepoAction.Delete delete
            when delete.folder().isPresent() -> {
                title = " Delete local clone ";
                rows.add(lineElement(Line.from(
                        Span.styled("! ", Style.EMPTY.fg(theme.error()).bold()),
                        Span.raw("Delete the folder "),
                        Span.styled(
                                delete.folder().get().toString(),
                                referenceStyle().bold()),
                        Span.raw("?"))));
                if (delete.outcome().isEmpty()) {
                    rows.add(lineElement(line(
                            "GitHub has no copy any more: this is the last one of", Style.EMPTY.fg(theme.warning()))));
                    delete.lost()
                            .forEach(lost ->
                                    rows.add(lineElement(line("  · " + lost, Style.EMPTY.fg(theme.warning())))));
                    rows.add(lineElement(line("It cannot be undone.", theme.label())));
                    rows.add(lineElement(line("Type " + delete.repo().fullName() + " to confirm:", theme.label())));
                    rows.add(lineElement(typedLine(delete)));
                }
                if (delete.running().isPresent()) {
                    rows.add(lineElement(pending("Asking GitHub and git again, then deleting")));
                }
            }
            case RepoAction.Delete delete -> title = " Delete ";
            case RepoAction.Bulk _ -> throw new IllegalStateException("drawn by bulkDialog");
        }
        action.outcome().ifPresent(note -> rows.add(lineElement(noteLine(note))));
        return dialog(title, rows.toArray(Element[]::new))
                .rounded()
                .borderColor(action instanceof RepoAction.Delete ? theme.error() : theme.accent())
                .width(60)
                .length(rows.size() + 2);
    }

    private Line typedLine(RepoAction.Delete delete) {
        return typedLine(delete.typed(), delete.confirmed(), delete.typing());
    }

    private Line typedLine(String text, boolean confirmed, boolean typing) {
        Style typed = confirmed ? Style.EMPTY.fg(theme.error()).bold() : Style.EMPTY;
        List<Span> spans = new ArrayList<>(
                List.of(Span.styled("> ", Style.EMPTY.fg(theme.accent()).bold())));
        spans.addAll(typedSpans(text, typing, typed, Integer.MAX_VALUE));
        return Line.from(spans);
    }

    /**
     * A change on repositories of the list: what it does, each repository with what GitHub said about it or what the
     * change came to, the warnings, then the phrase to type. The repositories take the rows the terminal has left.
     */
    private Element bulkDialog(RepoAction.Bulk bulk, int width, int height) {
        RepoAction.Change change = bulk.change();
        int count = bulk.targets().size();
        boolean asking = bulk.outcome().isEmpty() && bulk.running().isEmpty();
        Style warning = Style.EMPTY.fg(theme.warning());
        List<Line> head = new ArrayList<>();
        List<Span> question = new ArrayList<>();
        if (change.typed()) {
            question.add(Span.styled("! ", Style.EMPTY.fg(theme.error()).bold()));
        }
        String subject = count == 1 ? bulk.repo().fullName() : count + " " + change.nouns(count);
        Span named = Span.styled(subject, count == 1 ? referenceStyle().bold() : Style.EMPTY.bold());
        switch (change) {
            case SYNC_FORKS -> question.addAll(List.of(Span.raw("Sync "), named, Span.raw(" from upstream?")));
            case DELETE_FORKS -> question.addAll(List.of(Span.raw("Delete "), named, Span.raw(" on GitHub?")));
            case DELETE_CLONES ->
                question.addAll(List.of(Span.raw("Delete the local clone of "), named, Span.raw("?")));
            case ARCHIVE -> question.addAll(List.of(Span.raw("Archive "), named, Span.raw(" on GitHub?")));
            case UNARCHIVE -> question.addAll(List.of(Span.raw("Unarchive "), named, Span.raw(" on GitHub?")));
            case MAKE_PUBLIC -> question.addAll(List.of(Span.raw("Make "), named, Span.raw(" public?")));
            case MAKE_PRIVATE -> question.addAll(List.of(Span.raw("Make "), named, Span.raw(" private?")));
            case STAR -> question.addAll(List.of(Span.raw("Star "), named, Span.raw(" on GitHub?")));
            case UNSTAR -> question.addAll(List.of(Span.raw("Unstar "), named, Span.raw(" on GitHub?")));
        }
        if (change == RepoAction.Change.DELETE_CLONES && count > 1) {
            question.clear();
            question.add(Span.styled("! ", Style.EMPTY.fg(theme.error()).bold()));
            question.addAll(List.of(Span.raw("Delete "), named, Span.raw(" from the disk?")));
        }
        head.add(Line.from(question));

        List<Line> tail = new ArrayList<>();
        if (asking) {
            switch (change) {
                case SYNC_FORKS ->
                    tail.add(line(
                            "Each default branch takes its upstream's commits. Clones stay as they are.",
                            theme.label()));
                case DELETE_FORKS -> {
                    tail.add(line("It cannot be undone. Local clones stay as they are.", warning));
                    long blocked = bulk.blockedCount();
                    if (!bulk.waitingForChecks() && blocked > 0) {
                        tail.add(
                                bulk.includeBlocked()
                                        ? line(
                                                "Their open pull requests close with them. Tab skips them.",
                                                Style.EMPTY.fg(theme.error()))
                                        : line(
                                                plural(String.valueOf(blocked), "fork")
                                                        + " with open pull requests, or unchecked, skipped. Tab includes.",
                                                warning));
                    }
                }
                case DELETE_CLONES -> {
                    tail.add(line("GitHub has no copy any more: each folder is the last copy of its", warning));
                    tail.add(line("branches, commits, stashes, changed, untracked and ignored files.", warning));
                    tail.add(line("It cannot be undone. Links inside are removed, never followed.", theme.label()));
                }
                case ARCHIVE -> {
                    tail.add(line("Archived, a repository is read-only: no push, issue or pull request.", warning));
                    tail.add(line("a on an archived repository unarchives it.", theme.label()));
                }
                case UNARCHIVE -> tail.add(line("They become writable again.", theme.label()));
                case MAKE_PUBLIC -> {
                    tail.add(line(
                            "Anyone can then read the code, its whole history and its issues.",
                            Style.EMPTY.fg(theme.error())));
                    tail.add(line("Check that no secret was ever committed: a copy cannot be called back.", warning));
                }
                case MAKE_PRIVATE -> {
                    tail.add(line("Stars and watchers of people without access are lost for good,", warning));
                    tail.add(line("and the public forks are detached from the repository.", warning));
                }
                case STAR ->
                    tail.add(line("Starring a repository you starred already changes nothing.", theme.label()));
                case UNSTAR ->
                    tail.add(line("They leave your stars. * on a repository stars it again.", theme.label()));
            }
            if (bulk.waitingForChecks()) {
                tail.add(pending(
                        "Asking GitHub for open pull requests, " + bulk.checks().size() + " of " + count));
            } else if (bulk.chosen().isEmpty()) {
                tail.add(line("Nothing to delete: Tab includes the forks with open pull requests.", warning));
            } else if (change.typed()) {
                tail.add(line("Type " + bulk.phrase() + " to confirm:", theme.label()));
                tail.add(typedLine(bulk.typed(), bulk.confirmed(), bulk.typing()));
            }
        }
        if (bulk.running().isPresent()) {
            int reached = Math.min(bulk.results().size() + 1, bulk.chosen().size());
            tail.add(pending(
                    change.doing() + ", " + reached + " of " + bulk.chosen().size()));
        }
        bulk.outcome().ifPresent(note -> tail.add(noteLine(note)));

        int dialogWidth = Math.min(width, 72);
        int room = Math.max(1, height - 4 - head.size() - tail.size());
        List<RepoAction.Target> shown = new ArrayList<>(bulk.targets());
        if (bulk.outcome().isPresent()) {
            // The failures first, where they are seen without scrolling
            shown.sort(Comparator.comparing((RepoAction.Target target) ->
                    bulk.result(target.repo()).map(AppState.OpenRepo.Note::ok).orElse(true)));
        }
        // When they do not all fit, the last row counts the others
        int fitting = shown.size() > room ? room - 1 : shown.size();
        int start = bulk.running().isPresent()
                ? windowStart(shown.size(), bulk.results().size(), fitting)
                : 0;
        int end = start + fitting;
        List<Line> targets = new ArrayList<>();
        for (RepoAction.Target target : shown.subList(start, end)) {
            targets.add(bulkRow(bulk, target, dialogWidth - 4));
        }
        if (fitting < shown.size()) {
            targets.add(line("  … " + (shown.size() - fitting) + " more", theme.label()));
        }

        List<Element> rows = new ArrayList<>();
        head.forEach(row -> rows.add(lineElement(row)));
        targets.forEach(row -> rows.add(lineElement(row)));
        tail.forEach(row -> rows.add(lineElement(row)));
        return dialog(" " + change.title(count) + " ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(change.typed() ? theme.error() : theme.accent())
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** One repository of a bulk change: what the change came to, or what was found before it. */
    private Line bulkRow(RepoAction.Bulk bulk, RepoAction.Target target, int inner) {
        RepoRef repo = target.repo();
        Optional<AppState.OpenRepo.Note> result = bulk.result(repo);
        boolean skipped = !bulk.waitingForChecks() && !bulk.chosen().contains(target);
        List<Span> spans = new ArrayList<>();
        if (result.isPresent()) {
            spans.add(
                    result.get().ok()
                            ? Span.styled("✓ ", Style.EMPTY.fg(theme.success()).bold())
                            : Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()));
        } else {
            spans.add(quiet(skipped ? "– " : "· "));
        }
        String name = repo.fullName();
        spans.add(Span.styled(
                fit(name, Math.min(CharWidth.of(name), Math.max(12, inner / 2))) + "  ", referenceStyle()));
        if (result.isPresent()) {
            spans.add(Span.styled(
                    result.get().text(), result.get().ok() ? theme.label() : Style.EMPTY.fg(theme.error())));
        } else if (target.folder().isPresent()) {
            spans.add(quiet(target.folder().get().toString()));
        } else if (bulk.change() == RepoAction.Change.DELETE_FORKS) {
            RepoAction.Check check = bulk.checks().get(repo);
            if (check == null) {
                spans.add(quiet("checking pull requests"));
            } else if (check.error().isPresent()) {
                spans.add(Span.styled("! not checked: " + check.error().get(), Style.EMPTY.fg(theme.warning())));
            } else if (!check.pulls().isEmpty()) {
                spans.add(Span.styled(
                        "! " + plural(String.valueOf(check.pulls().total()), "open pull request") + ": "
                                + String.join(", ", check.pulls().names())
                                + (check.pulls().unnamed() > 0
                                        ? " and " + check.pulls().unnamed() + " more"
                                        : ""),
                        Style.EMPTY.fg(theme.warning())));
            } else {
                spans.add(quiet("no open pull request"));
            }
        } else if (skipped) {
            spans.add(quiet("skipped"));
        }
        return Line.from(spans);
    }

    /**
     * One comment in full: who wrote it and when, then its text wrapped to the popup, scrolled by the arrows. {@code
     * changes} is whether its keys can change it, which a discussion does not offer.
     */
    private Element readerDialog(
            AppState.Reader reader, AppState.OpenRepo open, boolean changes, int width, int height, Instant now) {
        Comment comment = reader.comment();
        CommentText.Links links = open.textLinks();
        List<CommentText.Row> rows = CommentText.layout(comment.body(), readerTextWidth(width), links);
        List<CommentText.Link> found = CommentText.links(rows);
        List<CommentText.Place> chosen = reader.link() >= 0 && reader.link() < found.size()
                ? found.get(reader.link()).places()
                : List.of();
        TextSearch search = open.work().textSearch();
        String place = TextSearch.conversationPlace(
                open.repo(),
                open.work()
                        .detail()
                        .map(DetailScreen::number)
                        .or(() -> open.work().discussion().map(DiscussionScreen::number))
                        .orElse(0));
        Map<Integer, List<TextSearch.Piece>> marked =
                TextSearch.marked(rows, search.marks(place, TextSearch.key(comment)));
        int visible = readerRows(height);
        int start = Clamp.to(reader.scroll(), rows.size() - visible);
        int end = Math.min(rows.size(), start + visible);
        List<Element> elements = new ArrayList<>();
        String about = reader.description()
                ? " · description"
                : " · " + ago(comment.createdAt(), now) + (comment.inline() ? " · on the diff" : "")
                        + (comment.moderation().hidden()
                                ? " · " + comment.moderation().hiddenWords()
                                : "");
        elements.add(lineElement(Line.from(
                Span.raw(" "), Span.styled(comment.author(), Style.EMPTY.bold()), Span.styled(about, theme.label()))));
        List<Line> text = new ArrayList<>();
        for (int index = start; index < end; index++) {
            int at = index;
            Set<Integer> runs = chosen.stream()
                    .filter(run -> run.row() == at)
                    .map(CommentText.Place::run)
                    .collect(Collectors.toSet());
            text.add(indented(found(rowSpans(rows.get(index), rows.get(index).text(), runs), marked.get(index))));
        }
        elements.add(lines(text));
        String position = rows.size() > visible ? "  lines %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
        // The keys of the chosen link, Enter and o, are in the status bar: the popup's line keeps to its width
        String linkKeys = found.isEmpty() ? "" : " · tab link";
        String keys = !changes
                ? " ↑↓ scroll" + linkKeys + " · esc close"
                : reader.description()
                        ? " ↑↓ scroll" + linkKeys + " · e edit · R reply · + react · esc close"
                        : comment.inline()
                                ? " ↑↓ scroll" + linkKeys + " · H manage · + react · esc close"
                                : " ↑↓ scroll" + linkKeys + " · R reply · H manage · + react · esc close";
        int room = readerTextWidth(width);
        elements.add(lineElement(searchLine(search, place, TextSearch.key(comment), rows, room)
                .orElseGet(() -> line(withFind(keys + position, room), theme.label()))));
        return popup(reader.description() ? " Description " : " Comment ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    private Element detailPopup(
            PullPopup popup,
            DetailScreen detail,
            AppState.OpenRepo open,
            AgentState agents,
            Optional<Completion.Offer> offer,
            int width,
            int height) {
        return switch (popup) {
            case PullPopup.Title title -> titleDialog(title, detail.number(), Optional.empty(), width);
            case PullPopup.Body body -> bodyDialog(body, detail.number(), Optional.empty(), offer, width, height);
            case PullPopup.Compose compose ->
                composeDialog(compose, detail.number(), detail.note(), open.textLinks(), offer, width, height);
            // Only a pull request has a diff to comment on
            case PullPopup.ReviewCompose compose ->
                reviewComposeDialog(compose, (PullScreen) detail, offer, width, height);
            case PullPopup.Review review -> reviewDialog(review, (PullScreen) detail, offer, width, height);
            case PullPopup.Labels labels -> labelDialog(labels, detail.number(), width, height, false);
            // Only a pull request opens the diff
            case PullPopup.Diff diff ->
                diffDialog(
                        open.work().textSearch(),
                        diff,
                        (PullScreen) detail,
                        open.path().isPresent(),
                        open.path().isPresent() && ((PullScreen) detail).head().isPresent(),
                        width,
                        height);
            case PullPopup.Commits commits ->
                commits.diff().isPresent()
                        ? diffDialog(
                                open.work().textSearch(),
                                commits.diff().get(),
                                (PullScreen) detail,
                                false,
                                open.path().isPresent()
                                        && ((PullScreen) detail).head().isPresent(),
                                width,
                                height)
                        : commitsDialog(commits, (PullScreen) detail, width, height);
            case PullPopup.Links links -> linksDialog(links, detail, agents, width, height);
            // Only a pull request is in a stack
            case PullPopup.Stack stack -> stackDialog(stack, (PullScreen) detail, open, width, height);
            case PullPopup.StackMerge merge -> stackMergeDialog(merge, (PullScreen) detail, width);
            case PullPopup.Merge merge -> mergeDialog(merge, (PullScreen) detail, width);
            case PullPopup.CleanUp cleanUp -> agentView.cleanUpDialog(cleanUp, detail.number(), width, height);
            case PullPopup.Moderate moderate -> moderateDialog(moderate, detail.number(), width);
            case PullPopup.React react -> reactDialog(react, detail.number(), width);
            case PullPopup.Copilot copilot -> copilotDialog(copilot, detail, width);
            // Only a pull request has a branch to update
            case PullPopup.Update update -> updateDialog(update, (PullScreen) detail, width);
            case PullPopup.Transfer transfer -> transferDialog(transfer, detail.number(), width, height);
            case PullPopup.Base base -> baseDialog(base, (PullScreen) detail, width, height);
            case PullPopup.LinkBranch branch ->
                branch.picking()
                        .map(base -> branchesDialog(
                                base,
                                " Start " + branch.name().text() + " from  ",
                                " Base of the new branch: " + base.current() + " ",
                                " enter choose · esc back",
                                width,
                                height))
                        .orElseGet(() -> linkBranchDialog(branch, detail.number(), open, width));
            case PullPopup.Lock lock -> lockDialog(lock, detail.number(), width);
            // Only a pull request opens its checks
            case PullPopup.Checks checks ->
                checks.log().isPresent()
                        ? logDialog(
                                open.work().textSearch(),
                                checks.log().get(),
                                open.path().isPresent()
                                        && JobBrief.of(checks, (PullScreen) detail)
                                                .isPresent(),
                                width,
                                height)
                        : checksDialog(checks, (PullScreen) detail, width, height);
            case PullPopup.Relations relations -> relationsDialog(relations, detail, open, width, height);
        };
    }

    /** Wide enough for a question on two lines, narrow enough to leave the screen around it visible. */
    private static final int CONFIRM_WIDTH = 64;

    static int confirmWidth(int width) {
        return Math.min(CONFIRM_WIDTH, width - 4);
    }

    static int followUpRows(int height) {
        return Math.max(1, height - 12);
    }

    static List<String> followUpLines(String body, int width) {
        int room = Math.max(1, confirmWidth(width) - 5);
        List<String> rows = new ArrayList<>();
        body.lines().forEach(raw -> {
            String text = TerminalText.clean(raw);
            List<Integer> starts = TextEdit.starts(text, room);
            for (int i = 0; i < starts.size(); i++) {
                rows.add(text.substring(starts.get(i), i + 1 < starts.size() ? starts.get(i + 1) : text.length()));
            }
        });
        return rows;
    }

    /**
     * The confirmation of a proposed change, over the screen it changes: the question naming the exact change, then
     * Enter and Esc. Empty when nothing waits for Enter.
     */
    private Optional<Element> confirmDialog(AppState state, int width, int height) {
        List<Line> question = new ArrayList<>();
        List<Span> middle = List.of();
        // Esc on the cancel of a run leaves the run alone: "cancel" there would read as the opposite
        String esc = "cancel";
        boolean danger = false;
        boolean searchItems =
                state.screen() == Screen.SEARCH && !state.search().code().shown();
        if (state.screen() == Screen.DASHBOARD || searchItems) {
            Optional<Dashboard.Bulk.Proposal> proposal =
                    (searchItems ? state.search().bulk() : state.dashboard().bulk()).proposed();
            if (proposal.isEmpty()) {
                return Optional.empty();
            }
            question.add(questionLine(bulkQuestion(proposal.get())));
            middle = bulkReason(proposal.get());
        } else if (state.onAgents()) {
            Optional<AgentList.Proposal> proposal = state.agentRuns().list().proposed();
            if (proposal.isEmpty()) {
                return Optional.empty();
            }
            List<AgentQuestion> removals = proposal.get().removals();
            List<CloudRow> hidden = proposal.get().hidden();
            if (removals.isEmpty() && !hidden.isEmpty()) {
                return Optional.of(agentView.cloudConfirmation(proposal.get().change(), hidden, width));
            }
            Optional<AgentQuestion> run = state.agents()
                    .run(proposal.get().runId())
                    .or(() -> removals.stream().findFirst());
            if (run.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(agentView.agentConfirmation(
                    removals.isEmpty() ? run.get() : removals.getFirst(),
                    removals,
                    proposal.get().worktree(),
                    hidden,
                    width));
        } else if (state.screen() == Screen.INBOX) {
            Optional<Inbox.Triage.Proposal> proposal = state.inbox().triage().proposed();
            if (proposal.isEmpty()) {
                return Optional.empty();
            }
            question.add(questionLine(inboxQuestion(proposal.get())));
            question.add(line(
                    inboxConsequence(
                            proposal.get().operation(), proposal.get().threads().size() == 1),
                    theme.label()));
        } else if (state.screen() == Screen.REPOSITORY) {
            AppState.OpenRepo open = state.open();
            RepoWork work = open.work();
            if (work.discussion()
                    .filter(screen -> screen.edit().proposed().isPresent())
                    .isPresent()) {
                var discussion = work.discussion().get();
                question.add(questionLine(discussion.edit().proposed().get().question(discussion.number())));
            } else if (work.popup().orElse(null) instanceof RepoPopup.NewIssue issue
                    && issue.proposed()
                    && issue.draft().isPresent()) {
                RepoPopup.NewIssue.Draft draft = issue.draft().get();
                if (issue.destination().isPresent())
                    question.add(questionLine("Create “" + draft.title().text().strip() + "” in "
                            + open.repo().fullName() + " · " + draft.template().name() + "?"));
                else
                    question.add(questionLine(
                            "Create the issue \u201c" + draft.title().text().strip() + "\u201d in "
                                    + open.repo().fullName()
                                    + issue.parent()
                                            .map(parent -> " as a sub-issue of #" + parent)
                                            .orElse("")
                                    + "?"));
                if (!draft.extras().isEmpty()) {
                    question.add(line("With the template's " + String.join(", ", draft.extras()) + ".", theme.label()));
                }
            } else if (work.pull().flatMap(PullScreen::popup).orElse(null) instanceof PullPopup.Review review
                    && review.proposed()) {
                PullScreen pull = work.pull().get();
                int count = pull.pending().size();
                question.add(questionLine("Send your review of pull request #" + pull.number() + ": "
                        + review.event().words()
                        + (count == 0 ? "" : ", with " + plural(String.valueOf(count), "line comment"))
                        + "? Everyone who can read the pull request sees it."));
                review.text()
                        .ifPresent(text -> question.add(line(
                                "\u201c" + text.lines().findFirst().orElse("") + (text.contains("\n") ? " …" : "")
                                        + "\u201d",
                                theme.label())));
                danger = review.event() == ReviewEvent.REQUEST_CHANGES;
            } else if (work.pull().flatMap(PullScreen::popup).orElse(null) instanceof PullPopup.ReviewCompose compose
                    && compose.proposed()) {
                PullScreen pull = work.pull().get();
                question.add(questionLine(
                        compose.editing().isPresent()
                                ? "Save your edit of the review comment in pull request #" + pull.number() + "?"
                                : compose.replying().isPresent()
                                        ? "Reply in the thread on "
                                                + threadPlace(compose.replying().get()) + " in pull request #"
                                                + pull.number() + "? It is posted at once."
                                        : "Comment on "
                                                + compose.lines().orElseThrow().words()
                                                + reviewedCommit(compose, pull) + " in pull request #" + pull.number()
                                                + "? It is posted at once, on its own, not as part of a review."));
                String first = compose.text().orElse("").lines().findFirst().orElse("");
                question.add(line(
                        "\u201c" + first + (compose.text().orElse("").contains("\n") ? " …" : "") + "\u201d",
                        theme.label()));
            } else if (work.pull()
                    .flatMap(PullScreen::popup)
                    .flatMap(AppModel::pullDiffOf)
                    .flatMap(PullPopup.Diff::threads)
                    .flatMap(PullPopup.ReviewThreads::deletion)
                    .isPresent()) {
                PullScreen pull = work.pull().get();
                PullPopup.ReviewThreads.Deletion deletion = pull.popup()
                        .flatMap(AppModel::pullDiffOf)
                        .flatMap(PullPopup.Diff::threads)
                        .flatMap(PullPopup.ReviewThreads::deletion)
                        .orElseThrow();
                question.add(questionLine("Delete your review comment in pull request #" + pull.number()
                        + "? GitHub cannot bring it back."));
                String first =
                        deletion.note().body().strip().lines().findFirst().orElse("");
                question.add(line("\u201c" + first + "\u201d", theme.label()));
                if (deletion.running().isPresent()) {
                    question.add(pending("Deleting the comment"));
                }
                deletion.failure().ifPresent(message -> question.add(failure("GitHub refused: " + message)));
                danger = true;
            } else if (work.pull()
                    .flatMap(PullScreen::popup)
                    .flatMap(AppModel::pullDiffOf)
                    .flatMap(PullPopup.Diff::threads)
                    .flatMap(PullPopup.ReviewThreads::resolution)
                    .isPresent()) {
                PullScreen pull = work.pull().get();
                PullPopup.ReviewThreads.Resolution resolution = pull.popup()
                        .flatMap(AppModel::pullDiffOf)
                        .flatMap(PullPopup.Diff::threads)
                        .flatMap(PullPopup.ReviewThreads::resolution)
                        .orElseThrow();
                question.add(questionLine((resolution.resolves() ? "Resolve" : "Unresolve") + " the thread on "
                        + threadPlace(resolution.thread()) + " in pull request #" + pull.number() + "?"));
                resolution.thread().comments().stream()
                        .findFirst()
                        .ifPresent(note -> question.add(line(
                                "\u201c"
                                        + note.body()
                                                .strip()
                                                .lines()
                                                .findFirst()
                                                .orElse("") + "\u201d",
                                theme.label())));
                if (resolution.running().isPresent()) {
                    question.add(pending(resolution.resolves() ? "Resolving the thread" : "Unresolving the thread"));
                }
                resolution.failure().ifPresent(message -> question.add(failure("GitHub refused: " + message)));
            } else if (work.pull()
                    .flatMap(PullScreen::popup)
                    .flatMap(AppModel::pullDiffOf)
                    .flatMap(PullPopup.Diff::viewed)
                    .flatMap(PullPopup.Viewed::toggle)
                    .isPresent()) {
                PullScreen pull = work.pull().get();
                PullPopup.Viewed.Toggle toggle = pull.popup()
                        .flatMap(AppModel::pullDiffOf)
                        .flatMap(PullPopup.Diff::viewed)
                        .flatMap(PullPopup.Viewed::toggle)
                        .orElseThrow();
                question.add(questionLine((toggle.viewed() ? "Mark " : "Unmark ") + toggle.path()
                        + " as viewed in pull request #" + pull.number()
                        + "? Only you see it."));
                if (toggle.running().isPresent()) {
                    question.add(pending("Telling GitHub"));
                }
                toggle.failure().ifPresent(message -> question.add(failure("GitHub refused: " + message)));
            } else if (work.detail().flatMap(DetailScreen::popup).orElse(null) instanceof PullPopup.Labels labels
                    && labels.proposed().isPresent()) {
                PullPopup.Labels.RepoLabel change = labels.proposed().get();
                question.add(questionLine(labelQuestion(open.repo(), change)));
                if (!change.create()) {
                    question.add(line(labelUsesLine(change), theme.label()));
                    danger = true;
                }
            } else if (AppState.listOf(state.repoPopup().orElse(null))
                    .flatMap(RepoPopup.ListState::proposed)
                    .isPresent()) {
                CloneChange change = AppState.listOf(state.repoPopup().orElse(null))
                        .flatMap(RepoPopup.ListState::proposed)
                        .orElseThrow();
                question.add(questionLine(CloneChangeText.question(change)));
                CloneChangeText.listed(change).forEach(text -> question.add(line(text, theme.label())));
                CloneChangeText.caution(change).ifPresent(text -> question.add(line(text, theme.label())));
                danger = CloneChangeText.dangerous(change);
            } else if (work.pull().isPresent()) {
                PullScreen pull = work.pull().get();
                if (pull.proposed().isEmpty() || pull.detail().isEmpty()) {
                    return Optional.empty();
                }
                PullOperation proposed = pull.proposed().get();
                danger = proposed == PullOperation.DELETE_COMMENT;
                if (proposed == PullOperation.COMMENT
                        && pull.change().orElse(null) instanceof PullChange.Comment comment
                        && comment.followUp()) {
                    question.add(questionLine(
                            "Post this visible comment on " + open.repo().fullName() + "#" + pull.number() + "?"));
                    question.add(line("✦ Copilot cloud may use GitHub AI credits and Actions minutes.", theme.label()));
                    List<String> rows = followUpLines(comment.body(), width);
                    int visible = followUpRows(height);
                    int from = 0;
                    if (rows.size() > visible && pull.popup().orElse(null) instanceof PullPopup.Compose compose) {
                        from = Math.min(compose.followUpScroll().orElse(0), rows.size() - visible);
                        question.add(line(
                                "↑↓ scroll · " + (from + 1) + "–" + (from + visible) + " of " + rows.size(),
                                theme.label()));
                    }
                    rows.subList(from, Math.min(from + visible, rows.size()))
                            .forEach(text -> question.add(Line.from(Span.raw(text))));
                } else {
                    question.add(questionLine(pull.change()
                            .filter(_ -> proposed.edit())
                            .map(change -> PullPlan.question(pull.detail().get(), change))
                            .orElseGet(() -> proposed == PullOperation.CHECK_OUT
                                    ? RepoPlan.checkOutWords(open, pull.head().get()) + "?"
                                    : PullPlan.question(pull.detail().get(), proposed))));
                }
                if (pull.change().orElse(null) instanceof PullChange.ApproveRuns runs
                        && proposed == PullOperation.APPROVE_RUNS) {
                    question.addAll(approvalCautions(runs.approval(), true));
                    danger = runs.approval().changesWorkflows();
                }
            } else if (work.issue().isPresent()) {
                IssueScreen issue = work.issue().get();
                if (issue.proposed().isEmpty() || issue.head().isEmpty()) {
                    return Optional.empty();
                }
                PullOperation proposed = issue.proposed().get();
                danger = proposed == PullOperation.DELETE_COMMENT;
                question.add(questionLine(IssuePlan.question(
                        issue.head().get(), proposed, issue.change().filter(_ -> proposed.edit()))));
                if (proposed == PullOperation.LINK_BRANCH
                        && issue.change().orElse(null) instanceof PullChange.LinkBranch branch) {
                    question.add(line(RepoPlan.afterBranch(open, branch), theme.label()));
                }
                middle = proposed.closes() ? issueReasonChip(proposed, issue) : List.of();
            } else if (work.popup().orElse(null) instanceof RepoPopup.Commit commit && commit.proposed()) {
                String files = commit.amend().isPresent() && commit.paths().isEmpty()
                        ? "message only"
                        : commit.paths().isEmpty()
                                ? "every change (" + plural(String.valueOf(commit.count()), "file") + ")"
                                : plural(String.valueOf(commit.count()), "marked file");
                if (commit.amend().isPresent()) {
                    var head = commit.amend().get();
                    danger = head.pushed().isPresent();
                    head.pushed()
                            .ifPresent(remote -> question.add(line(
                                    head.sha().substring(0, 7) + " is already on " + remote
                                            + ": after the amend, P must force the push",
                                    Style.EMPTY.fg(theme.error()))));
                }
                question.add(questionLine((commit.amend().isPresent() ? "Amend last commit, " : "Commit ") + files
                        + " on " + commit.branch() + ": \u201c"
                        + commit.message().title().text().strip() + "\u201d?"));
                commit.paths().stream().limit(6).forEach(path -> question.add(line("  " + path, theme.label())));
                if (commit.paths().size() > 6) {
                    question.add(line("  … " + (commit.paths().size() - 6) + " more", theme.label()));
                }
            } else if (work.popup().orElse(null) instanceof RepoPopup.NewPull pull && pull.proposed()) {
                RepoRef into = pull.chosen().map(RepoPopup.NewPull.Target::repo).orElse(open.repo());
                question.add(questionLine("Open the pull request \u201c"
                        + pull.message().title().text().strip()
                        + "\u201d in " + into.fullName() + ", from " + pull.head() + " into "
                        + pull.base().text().strip() + "?"));
            } else if (work.popup().orElse(null) instanceof RepoPopup.ApproveRun approve && approve.proposed()) {
                RunApproval approval = approve.approval().orElseThrow();
                question.add(questionLine(RunApprovalText.question(approval)));
                question.addAll(approvalCautions(approval, false));
                danger = approval.changesWorkflows();
            } else if (work.popup().orElse(null) instanceof RepoPopup.NewTag tag && tag.proposed()) {
                question.add(questionLine(newTagQuestion(tag, open)));
            } else if (work.popup()
                    .flatMap(AppModel::commitDiffOf)
                    .flatMap(PullPopup.Diff::comments)
                    .flatMap(PullPopup.CommitComments::deletion)
                    .isPresent()) {
                PullPopup.Diff shown =
                        work.popup().flatMap(AppModel::commitDiffOf).orElseThrow();
                PullPopup.CommitComments.Deletion deletion =
                        shown.comments().orElseThrow().deletion().orElseThrow();
                String where = deletion.comment()
                        .place()
                        .map(place -> place.path() + (place.line() > 0 ? " line " + place.line() : ""))
                        .orElse("the whole commit");
                question.add(questionLine("Delete your comment on " + where + " of the commit "
                        + shown.commit().map(Commit::shortSha).orElse("") + "? GitHub cannot bring it back."));
                String first =
                        deletion.comment().body().strip().lines().findFirst().orElse("");
                question.add(line("\u201c" + first + "\u201d", theme.label()));
                if (deletion.running().isPresent()) {
                    question.add(pending("Deleting the comment"));
                }
                deletion.failure().ifPresent(message -> question.add(failure("GitHub refused: " + message)));
                danger = true;
            } else if (work.popup().orElse(null) instanceof RepoPopup.CommitCompose compose && compose.proposed()) {
                question.add(questionLine(
                        (compose.editing().isPresent() ? "Save your edit of the comment on " : "Comment on ")
                                + compose.where() + " of the commit "
                                + compose.commit().shortSha() + " in "
                                + open.repo().fullName() + "? Anyone who can read the"
                                + " repository sees it on the commit's page."));
                String first = compose.text().orElse("").lines().findFirst().orElse("");
                question.add(line(
                        "\u201c" + first + (compose.text().orElse("").contains("\n") ? " …" : "") + "\u201d",
                        theme.label()));
            } else if (work.popup().orElse(null) instanceof RepoPopup.Tags tags
                    && tags.deletion().filter(RepoPopup.Tags.Deletion::proposed).isPresent()) {
                RepoPopup.Tags.Deletion deletion = tags.deletion().get();
                question.add(questionLine(tagDeletionQuestion(deletion)));
                question.addAll(tagDeletionCautions(deletion));
                danger = deletion.selected()
                        .flatMap(RepoPopup.Tags.Choice::remote)
                        .isPresent();
            } else if (work.popup().orElse(null) instanceof RepoPopup.Tags tags
                    && tags.pushing().isPresent()) {
                question.add(questionLine("Push the tag " + tags.pushing().get().name() + " to " + tags.remote()
                        + "? Only this tag is pushed, and a workflow triggered by tags may start."));
            } else if (work.popup().orElse(null) instanceof RepoPopup.Topics topics
                    && topics.proposed().isPresent()) {
                question.add(questionLine(
                        topicQuestion(open.repo(), topics.proposed().get())));
            } else if (work.popup().orElse(null) instanceof RepoPopup.Settings settings && settings.proposed()) {
                question.add(
                        questionLine("Change the settings of " + open.repo().fullName() + "?"));
                question.addAll(settingsChanges(settings.changes()));
            } else if (work.popup().orElse(null) instanceof RepoPopup.PushTarget target
                    && target.tag().isPresent()
                    && target.chosen().isPresent()) {
                question.add(questionLine("Push the tag " + target.tag().get().name() + " to "
                        + target.chosen().get()
                        + "? Only this tag is pushed, and a workflow triggered by tags may start."));
            } else if (work.popup().orElse(null) instanceof SecurityPopup security
                    && security.dismissal()
                            .filter(SecurityPopup.Dismissal::proposed)
                            .isPresent()) {
                question.addAll(securityView.dismissalLines(
                        open.repo(), security.dismissal().get()));
            } else if (work.popup().orElse(null) instanceof RepoPopup.Watch watch && watch.proposed()) {
                question.add(questionLine(watchQuestion(open.repo(), watch.chosen())));
            } else if (work.popup().orElse(null) instanceof RepoPopup.Rerun rerun && rerun.proposed()) {
                RepoPopup.Rerun.Scope scope = rerun.chosen().orElseThrow();
                question.add(questionLine("Re-run " + AppModel.rerunWhat(rerun, scope) + " on the same commit?"));
                question.add(line(rerunConsequence(rerun, scope), theme.label()));
            } else if (work.popup().orElse(null) instanceof RepoPopup.CancelRun cancel && cancel.proposed()) {
                WorkflowRun run = cancel.run();
                question.add(questionLine("Cancel the run " + run.workflow() + " #" + run.number() + " \u201c"
                        + run.title() + "\u201d on " + run.branch() + " in "
                        + open.repo().fullName() + "?"));
                danger = true;
                esc = KeyMap.KEEP_RUNNING;
            } else if (work.popup().orElse(null) instanceof RepoPopup.Dispatch dispatch && dispatch.proposed()) {
                question.add(questionLine("Run the workflow \u201c" + dispatch.name() + "\u201d on " + dispatch.ref()
                        + " in " + open.repo().fullName() + "?"));
                dispatch.inputs().entrySet().stream()
                        .limit(6)
                        .forEach(entry -> question.add(line(entry.getKey() + ": " + entry.getValue(), theme.label())));
                if (dispatch.inputs().size() > 6) {
                    question.add(line("… " + (dispatch.inputs().size() - 6) + " more inputs", theme.label()));
                }
            } else if (open.proposed().isPresent()) {
                RepoOperation proposed = open.proposed().get();
                question.add(questionLine(proposal(
                        open, RepoPlan.of(open), proposed, state.picker().login())));
                if (proposed == RepoOperation.ADD_FORK_REMOTE) {
                    question.add(line(
                            "Upstream: "
                                    + RepoPlan.forkParent(open)
                                            .map(RepoRef::fullName)
                                            .orElse("unknown"),
                            theme.label()));
                    question.add(line(open.root().resolve(open.repo().name()).toString(), theme.label()));
                }
                if (proposed == RepoOperation.TRACK_DEFAULT) {
                    question.add(line("Only the clone's git config changes: no commit, no file.", theme.label()));
                }
                if (proposed == RepoOperation.RESET) {
                    question.add(line(RepoPlan.RESET_KEEPS, Style.EMPTY.fg(theme.warning())));
                    danger = true;
                }
                if (proposed == RepoOperation.TRUST) {
                    open.note().ifPresent(note -> question.add(line(note.text(), theme.label())));
                    question.add(line(TRUST_WARNING, Style.EMPTY.fg(theme.warning())));
                    danger = true;
                }
                if (proposed == RepoOperation.DELETE_BRANCH) {
                    question.addAll(deletionCautions(open));
                    danger = true;
                }
            } else if (work.onItemList() && work.bulk().proposed().isPresent()) {
                Dashboard.Bulk.Proposal proposal = work.bulk().proposed().get();
                question.add(questionLine(bulkQuestion(proposal)));
                middle = bulkReason(proposal);
            } else {
                return Optional.empty();
            }
        } else {
            return Optional.empty();
        }
        return Optional.of(confirmation(question, middle, esc, danger, width));
    }

    Element confirmation(List<Line> question, List<Span> middle, String esc, boolean danger, int width) {
        int dialogWidth = confirmWidth(width);
        List<Element> rows = new ArrayList<>();
        for (Line line : question) {
            wrap(line, dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row))));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(padded(confirmChips(middle, esc))));
        return dialog(" Confirm ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(danger ? theme.error() : theme.accent())
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** The question q asks before gh-luna exits. */
    private Element quitDialog(AppState state, int width) {
        Line chips = Line.from(
                Span.styled(" enter ", theme.keyChip()),
                Span.styled(" quit   ", theme.keyLabel()),
                Span.styled(" esc ", theme.keyChip()),
                Span.styled(" cancel", theme.keyLabel()));
        int dialogWidth = confirmWidth(width);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(padded(questionLine("Quit gh-luna?"))));
        var runs = state.agents().runs();
        long tabs = runs.stream().filter(AgentQuestion::tabOpen).count();
        long local = runs.stream()
                .filter(run -> run.running() && run.inTab().isEmpty())
                .count();
        long unread = runs.stream()
                .filter(run -> !run.running() && !run.seen() && !run.tabOpen())
                .count();
        if (tabs > 0)
            rows.add(lineElement(padded(
                    line(tabs == 1 ? "1 Herdr tab stays open." : tabs + " Herdr tabs stay open.", theme.label()))));
        if (local > 0)
            rows.add(lineElement(
                    padded(line(local == 1 ? "1 local agent stops." : local + " local agents stop.", theme.label()))));
        if (unread > 0)
            rows.add(lineElement(padded(line(
                    unread == 1 ? "1 unread result will be lost." : unread + " unread results will be lost.",
                    theme.label()))));
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(padded(chips)));
        return dialog(" Quit ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.accent())
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** One thread is named by its title, several are counted. */
    private static String inboxQuestion(Inbox.Triage.Proposal proposal) {
        List<Notification> threads = proposal.threads();
        String named = threads.size() == 1
                ? "\u201c" + fit(threads.getFirst().title(), 50).strip() + "\u201d"
                : threads.size() + " notifications";
        return switch (proposal.operation()) {
            case READ -> "Mark " + named + " as read?";
            case DONE -> "Mark " + named + " as done?";
            case UNSUBSCRIBE -> "Unsubscribe from " + named + "?";
        };
    }

    /** What the change does on GitHub, past what its name says. */
    private static String inboxConsequence(InboxOperation operation, boolean one) {
        String they = one ? "It" : "They";
        String them = one ? "it" : "them";
        return switch (operation) {
            case READ -> they + " will stay in the inbox.";
            case DONE ->
                they + " will leave the inbox until something new happens on " + them + ". gh-luna cannot bring " + them
                        + " back: GitHub's inbox can.";
            case UNSUBSCRIBE ->
                "GitHub stops notifying you until you comment or are mentioned. A repository you watch still notifies."
                        + " " + they + " will stay in the inbox until marked done.";
        };
    }

    /** One column of space after the dialog's border. */
    static Line padded(Line line) {
        return Line.from(Span.raw(" ")).append(line);
    }

    /** A close that names an issue takes x again for the other reason. */
    private List<Span> bulkReason(Dashboard.Bulk.Proposal proposal) {
        return proposal.operation().closes() && namesIssues(proposal.items())
                ? reasonChip(proposal.operation())
                : List.of();
    }

    /**
     * The merge popup: how the pull request stands, the merges it accepts now with each method its repository allows,
     * and the exact question for the row under the cursor. Enter confirms that row.
     */
    private Element mergeDialog(PullPopup.Merge merge, PullScreen pull, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        pull.head().ifPresent(request -> rows.add(lineElement(padded(mergeLine(request)))));
        for (int index = 0; index < merge.choices().size(); index++) {
            boolean selected = index == merge.cursor();
            MergeChoice choice = merge.choices().get(index);
            Style style =
                    choice.operation() == PullOperation.ADMIN_MERGE ? Style.EMPTY.fg(theme.warning()) : Style.EMPTY;
            rows.add(lineElement(
                    selectable(List.of(marker(selected), Span.styled(choice.label(), style)), selected, inner)));
        }
        rows.add(lineElement(Line.empty()));
        merge.chosen()
                .flatMap(choice -> pull.detail().map(detail -> PullPlan.question(detail, choice)))
                .ifPresent(question ->
                        wrap(questionLine(question), inner - 1).forEach(row -> rows.add(lineElement(padded(row)))));
        rows.add(lineElement(chooseKeys("choose", "confirm")));
        String title = pull.head()
                .map(request -> " Merge #" + request.number() + " into " + request.base() + " ")
                .orElse(" Merge ");
        return popup(title, rows).width(dialogWidth).length(rows.size() + 2);
    }

    /**
     * The merge popup of a stacked pull request: the methods the repository allows, a line on what GitHub does not
     * support for a stack, and once Enter chose a method, the question that names every pull request the merge takes,
     * bottom first, which a second Enter confirms.
     */
    private Element stackMergeDialog(PullPopup.StackMerge merge, PullScreen pull, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        Optional<StackPlace> place = pull.head().flatMap(PullRequest::stack);
        Optional<Stack> stack = pull.stack()
                .current()
                .filter(value ->
                        place.filter(at -> at.stack() == value.number()).isPresent());
        List<Integer> taken = stack.map(value -> value.mergedWith(pull.number()).stream()
                        .map(Stack.Pull::number)
                        .toList())
                .orElse(List.of());
        if (stack.isEmpty()) {
            rows.add(lineElement(padded(pull.stack()
                    .failure()
                    .map(message -> failure("Cannot read the stack: " + message))
                    .orElseGet(() -> pending("Asking GitHub which pull requests the merge takes")))));
        } else {
            wrap(
                            line(
                                    "Takes " + StackMerge.named(taken) + " of stack #"
                                            + stack.get().number() + ", bottom first, into "
                                            + stack.get().base(),
                                    theme.label()),
                            inner - 1)
                    .forEach(row -> rows.add(lineElement(padded(row))));
        }
        rows.add(lineElement(padded(line("GitHub has no admin merge or auto-merge for a stack", theme.label()))));
        rows.add(lineElement(Line.empty()));
        for (int index = 0; index < merge.methods().size(); index++) {
            boolean selected = index == merge.cursor();
            rows.add(lineElement(selectable(
                    List.of(
                            marker(selected),
                            Span.raw(merge.methods().get(index).label())),
                    selected,
                    inner)));
        }
        rows.add(lineElement(Line.empty()));
        if (merge.confirming() && !taken.isEmpty() && merge.chosen().isPresent()) {
            String question = "Merge " + StackMerge.named(taken) + " of stack #"
                    + stack.get().number() + " into " + stack.get().base() + " by "
                    + merge.chosen().get().api() + "?";
            wrap(questionLine(question), inner - 1).forEach(row -> rows.add(lineElement(padded(row))));
            rows.add(lineElement(padded(Line.from(
                    Span.styled(" enter ", theme.keyChip()),
                    Span.styled(" merge   ", theme.keyLabel()),
                    Span.styled(" esc ", theme.keyChip()),
                    Span.styled(" back", theme.keyLabel())))));
        } else {
            rows.add(lineElement(chooseKeys("method", "select")));
        }
        String title = place.map(at -> " Merge stack #" + at.stack() + " up to #" + pull.number() + " ")
                .orElse(" Merge ");
        return popup(title, rows).width(dialogWidth).length(rows.size() + 2);
    }

    /** The stack merge GitHub runs, or its result: one line above the status bar, on every screen. */
    private Line stackMergeLine(StackMerge merge, int width) {
        Style style = switch (merge.status()) {
            case PENDING -> Style.EMPTY.fg(theme.warning());
            case MERGED, ENQUEUED -> Style.EMPTY.fg(theme.success());
            case FAILED, UNAVAILABLE -> Style.EMPTY.fg(theme.error()).bold();
            case EXPIRED -> Style.EMPTY.fg(theme.warning());
        };
        return Line.from(Span.styled(" " + fit(merge.summary(), Math.max(1, width - 2)), style));
    }

    /** The keys of a dialog that picks one of its rows: move, take it, or cancel. */
    Line chooseKeys(String move, String enter) {
        return chooseKeys(move, enter, "cancel");
    }

    Line chooseKeys(String move, String enter, String esc) {
        return padded(Line.from(
                Span.styled(" ↑↓ ", theme.keyChip()),
                Span.styled(" " + move + "   ", theme.keyLabel()),
                Span.styled(" enter ", theme.keyChip()),
                Span.styled(" " + enter + "   ", theme.keyLabel()),
                Span.styled(" esc ", theme.keyChip()),
                Span.styled(" " + esc, theme.keyLabel())));
    }

    /**
     * The comment popup: whose comment it is and how it starts, then hide with each reason, or unhide, and delete.
     * Enter proposes the row under the cursor, and the confirmation names it.
     */
    private Element moderateDialog(PullPopup.Moderate moderate, int number, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        Comment comment = moderate.comment();
        List<Element> rows = new ArrayList<>();
        String first = comment.body()
                .lines()
                .map(String::strip)
                .filter(text -> !text.isEmpty())
                .findFirst()
                .orElse("(no text)");
        rows.add(lineElement(padded(Line.from(
                Span.styled(comment.author(), Style.EMPTY.bold()), Span.styled(" · " + first, theme.label())))));
        if (comment.moderation().hidden()) {
            rows.add(lineElement(padded(line(capitalised(comment.moderation().hiddenWords()), theme.label()))));
        }
        rows.add(lineElement(Line.empty()));
        for (int index = 0; index < moderate.choices().size(); index++) {
            boolean selected = index == moderate.cursor();
            PullPopup.Moderate.Choice choice = moderate.choices().get(index);
            Style style =
                    choice.operation() == PullOperation.DELETE_COMMENT ? Style.EMPTY.fg(theme.error()) : Style.EMPTY;
            rows.add(lineElement(
                    selectable(List.of(marker(selected), Span.styled(choice.label(), style)), selected, inner)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(chooseKeys("choose", "select")));
        String what = comment.inline() ? " Diff comment" : " Comment";
        return popup(what + " on #" + number + " ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /**
     * The reaction popup: what it is on and how it starts, then GitHub's eight reactions, the user's own ticked, with
     * how many each has. A tick the user changed is marked + or -.
     */
    private Element reactDialog(PullPopup.React react, int number, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        Comment comment = react.comment();
        List<Element> rows = new ArrayList<>();
        String first = comment.body()
                .lines()
                .map(String::strip)
                .filter(text -> !text.isEmpty())
                .findFirst()
                .orElse("(no text)");
        rows.add(lineElement(padded(Line.from(
                Span.styled(comment.author(), Style.EMPTY.bold()), Span.styled(" · " + first, theme.label())))));
        rows.add(lineElement(Line.empty()));
        if (react.failure().isPresent()) {
            rows.add(lineElement(failure(react.failure().get())));
        } else if (react.reactions().isEmpty()) {
            rows.add(lineElement(pending("Asking GitHub for the reactions")));
        } else {
            Reactions reactions = react.reactions().get();
            if (!reactions.allowed()) {
                rows.add(lineElement(padded(
                        line("GitHub does not let you react: locked or archived", Style.EMPTY.fg(theme.warning())))));
            }
            Reaction[] all = Reaction.values();
            for (int index = 0; index < all.length; index++) {
                Reaction reaction = all[index];
                boolean selected = react.ready() && index == react.cursor();
                boolean ticked = react.chosen().contains(reaction);
                boolean changed = ticked != reactions.mine().contains(reaction);
                // The count follows the tick, as GitHub shows it once the change is made
                int count = reactions.count(reaction) + (changed ? (ticked ? 1 : -1) : 0);
                rows.add(lineElement(selectable(
                        List.of(
                                marker(selected),
                                checkbox(ticked),
                                // The heart is one column wide where the others take two: the words stay aligned
                                Span.raw(reaction.emoji() + " ".repeat(3 - CharWidth.of(reaction.emoji()))),
                                Span.styled(fit(reaction.words(), 12), Style.EMPTY),
                                Span.styled(count > 0 ? String.valueOf(count) : "", theme.label()),
                                Span.styled(changed ? (ticked ? " +" : " -") : "", Style.EMPTY.fg(theme.warning()))),
                        selected,
                        inner)));
            }
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(padded(Line.from(
                Span.styled(" space ", theme.keyChip()),
                Span.styled(" tick   ", theme.keyLabel()),
                Span.styled(" enter ", theme.keyChip()),
                Span.styled(" done   ", theme.keyLabel()),
                Span.styled(" esc ", theme.keyChip()),
                Span.styled(" cancel", theme.keyLabel())))));
        String what = react.description() ? " React to the description of #" : " React to a comment on #";
        return popup(what + number + " ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /**
     * The Copilot popup: whether Copilot has reviewed the pull request already, then one row per effort. Enter proposes
     * the row under the cursor, and the confirmation says that a review uses Copilot credits.
     */
    private Element copilotDialog(PullPopup.Copilot copilot, DetailScreen detail, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        String history = switch (copilot.earlier()) {
            case 0 -> "Copilot has not reviewed it yet";
            case 1 -> "Copilot has reviewed it once";
            default -> "Copilot has reviewed it " + copilot.earlier() + " times";
        };
        String when = copilot.last()
                .filter(instant -> instant.isAfter(Instant.EPOCH))
                .map(instant -> ", the latest " + ago(instant, Instant.now(clock)))
                .orElse("");
        rows.add(lineElement(padded(line(history + when, theme.label()))));
        rows.add(lineElement(padded(line("Each review uses Copilot credits", Style.EMPTY.fg(theme.warning())))));
        rows.add(lineElement(Line.empty()));
        for (int index = 0; index < copilot.choices().size(); index++) {
            boolean selected = index == copilot.cursor();
            rows.add(lineElement(selectable(
                    List.of(
                            marker(selected),
                            Span.raw(copilot.choices().get(index).label())),
                    selected,
                    inner)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(chooseKeys("effort", "select")));
        return popup(" Copilot review of #" + detail.number() + " ", rows)
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** The lock popup: what a lock means, then no reason and GitHub's reasons. Enter proposes the row under the cursor. */
    private Element lockDialog(PullPopup.Lock lock, int number, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(padded(line("Only collaborators may comment and react then", theme.label()))));
        rows.add(lineElement(Line.empty()));
        List<Optional<LockReason>> choices = PullPopup.Lock.choices();
        for (int index = 0; index < choices.size(); index++) {
            boolean selected = index == lock.cursor();
            rows.add(lineElement(selectable(
                    List.of(marker(selected), Span.raw(PullPopup.Lock.label(choices.get(index)))), selected, inner)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(chooseKeys("reason", "select")));
        return popup(" Lock the conversation of #" + number + " ", rows)
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /**
     * The update popup: how far behind GitHub says the branch is, then one row per method. Enter proposes the row under
     * the cursor, and the confirmation warns that a rebase rewrites the commits.
     */
    private Element updateDialog(PullPopup.Update update, PullScreen pull, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        Optional<PullRequest> head = pull.detail().map(PullDetail::pull);
        String base = head.map(PullRequest::base).orElse("the base branch");
        String branch = head.map(PullRequest::head).orElse("its branch");
        rows.add(lineElement(padded(line("Bring the latest " + base + " into " + branch, theme.label()))));
        if (head.filter(value -> "behind".equals(value.mergeState())).isPresent()) {
            rows.add(lineElement(
                    padded(line("Branch protection asks for it before a merge", Style.EMPTY.fg(theme.warning())))));
        }
        rows.add(lineElement(Line.empty()));
        for (int index = 0; index < update.choices().size(); index++) {
            boolean selected = index == update.cursor();
            rows.add(lineElement(selectable(
                    List.of(
                            marker(selected),
                            Span.raw(update.choices().get(index).label())),
                    selected,
                    inner)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(chooseKeys("method", "select")));
        return popup(" Update the branch of #" + pull.number() + " ", rows)
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /**
     * The base popup: the filter typed, then the branches of the repository with how far each is from the default
     * branch, the current base marked. A name no branch read has is offered as typed.
     */
    private Element baseDialog(PullPopup.Base base, PullScreen pull, int width, int height) {
        return branchesDialog(
                base,
                " Merge " + pull.head().map(PullRequest::head).orElse("its branch") + " into  ",
                " Base of #" + pull.number() + ": " + base.current() + " ",
                " enter propose · esc close",
                width,
                height);
    }

    /**
     * The branch to create for an issue: its name, where it goes and what it starts from, then what the clone does or why
     * nothing can be proposed yet.
     */
    private Element linkBranchDialog(PullPopup.LinkBranch branch, int number, AppState.OpenRepo open, int width) {
        int inner = Math.min(readerTextWidth(width), 72);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(line(" New branch for #" + number, theme.label())));
        rows.add(lineElement(cursorLine(" ", branch.name(), inner - 1)));
        rows.add(lineElement(Line.empty()));
        List<Line> notes = new ArrayList<>();
        branch.source().ifPresent(source -> {
            rows.add(lineElement(padded(field("From", branch.startsFrom().orElse("")))));
            String where = source.writable()
                    ? source.repo().fullName()
                    : source.fork()
                            .map(fork -> fork.fullName() + ", your fork")
                            .orElse(source.forkable() ? "a new fork under " + source.login() : "nowhere");
            rows.add(lineElement(padded(field("In", where))));
        });
        Optional<PullChange> change = branch.change();
        if (change.orElse(null) instanceof PullChange.LinkBranch ready) {
            if (!ready.source().writable()) {
                notes.add(line(
                        "You cannot push to " + ready.source().repo().fullName()
                                + ". If GitHub refuses the link from a fork, the branch is created without it.",
                        theme.label()));
            }
            notes.add(line(RepoPlan.afterBranch(open, ready), theme.label()));
        } else if (branch.source().isEmpty() && branch.failure().isEmpty()) {
            notes.add(pending("Asking GitHub where the branch can go"));
        } else {
            notes.add(failure(branch.refusal().orElse("")));
        }
        notes.stream()
                .flatMap(note -> wrap(note, inner - 2).stream())
                .forEach(note -> rows.add(lineElement(padded(note))));
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(line(" enter propose · tab base branch · esc cancel", theme.label())));
        return popup(" Create a branch ", rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(rows.size() + 2);
    }

    private Element branchesDialog(PullPopup.Base base, String lead, String title, String keys, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 60);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(Line.from(
                Span.styled(lead, theme.label()),
                Span.styled(
                        typedText(base.filter(), true, inner - CharWidth.of(lead) - 1),
                        Style.EMPTY.fg(theme.accent()).bold()))));
        int visible = Math.max(1, readerRows(height) - 3);
        base.failure().ifPresent(message -> rows.add(lineElement(failure(message))));
        List<Branch> shown = base.shown();
        if (base.branches().isEmpty()) {
            if (base.failure().isEmpty()) {
                rows.add(lineElement(pending("Asking GitHub for the branches")));
            }
        } else if (shown.isEmpty()) {
            rows.add(lineElement(base.typedName()
                    .map(_ -> line(" No branch read matches: enter proposes it as typed", theme.label()))
                    .orElseGet(() -> line(" No branch matches.", theme.label()))));
        } else {
            List<Line> lines = new ArrayList<>();
            int cursor = base.clampedCursor();
            Optional<String> typed = base.typedName();
            int longest = Stream.concat(shown.stream().map(Branch::name), typed.stream())
                    .mapToInt(CharWidth::of)
                    .max()
                    .orElse(0);
            int nameWidth = Math.max(4, Math.min(longest + 1, inner - 26));
            for (int index = 0; index < shown.size(); index++) {
                Branch branch = shown.get(index);
                List<Span> spans = new ArrayList<>(List.of(marker(index == cursor)));
                spans.add(Span.raw(fit(branch.name(), nameWidth)));
                spans.add(Span.styled(" " + branchGap(branch, base.defaultBranch()), theme.label()));
                if (branch.name().equals(base.current())) {
                    spans.add(Span.styled(" · current", Style.EMPTY.fg(theme.accent())));
                }
                lines.add(selectable(spans, index == cursor, inner));
            }
            // A cut list: the full name typed may be a branch past the ones read, which GitHub checks
            typed.ifPresent(name -> {
                boolean selected = cursor == shown.size();
                lines.add(selectable(
                        List.of(
                                marker(selected),
                                Span.raw(fit(name, nameWidth)),
                                Span.styled(" typed, not among those read", theme.label())),
                        selected,
                        inner));
            });
            window(lines, cursor, visible).forEach(row -> rows.add(lineElement(row)));
            if (base.cut() != BranchClient.BranchPage.Cut.NOTHING) {
                // A very large repository has branches whose date is not read: a newer one may be missing
                String listed = base.cut() == BranchClient.BranchPage.Cut.UNREAD
                        ? " Latest of the first " + BranchClient.BRANCH_PAGES * PullClient.PAGE_LIMIT
                        : " The " + PullClient.PAGE_LIMIT + " latest only";
                rows.add(lineElement(line(listed + ": type a full name to propose another", theme.label())));
            }
        }
        rows.add(lineElement(line(keys, theme.label())));
        return popup(title, rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    private Element transferDialog(PullPopup.Transfer picker, int number, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 64);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(Line.from(
                Span.styled(" Filter  ", theme.label()),
                Span.styled(
                        typedText(picker.filter(), true, inner - 10),
                        Style.EMPTY.fg(theme.accent()).bold()))));
        var shown = picker.shown();
        if (picker.failure().isPresent()) {
            rows.add(lineElement(failure(picker.failure().get())));
        } else if (picker.targets().isEmpty()) {
            rows.add(lineElement(pending("Asking GitHub for writable repositories")));
        } else if (shown.isEmpty()) {
            rows.add(lineElement(line(
                    picker.targets().get().isEmpty() ? " No writable destinations." : " No repository matches.",
                    theme.label())));
        } else {
            int visible = Math.max(1, readerRows(height) - 2);
            int start = windowStart(shown.size(), picker.cursor(), visible);
            for (int i = start; i < Math.min(start + visible, shown.size()); i++) {
                boolean selected = i == picker.cursor();
                rows.add(lineElement(selectable(
                        List.of(marker(selected), Span.raw(shown.get(i).repo().fullName())), selected, inner)));
            }
        }
        rows.add(lineElement(
                line(" enter propose · esc " + (picker.filter().isEmpty() ? "close" : "clear filter"), theme.label())));
        return popup(" Transfer #" + number + " to ", rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    private static String capitalised(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /**
     * A line broken at spaces to {@code width} columns, each span keeping its style. A word longer than the width
     * stays whole and is cut by the dialog's ellipsis.
     */
    static List<Line> wrap(Line line, int width) {
        List<Line> rows = new ArrayList<>();
        List<Span> current = new ArrayList<>();
        int used = 0;
        for (Span span : line.spans()) {
            String[] words = span.content().split("(?<= )");
            for (String word : words) {
                int length = CharWidth.of(word);
                int visible = CharWidth.of(word.stripTrailing());
                if (used > 0 && used + visible > width) {
                    rows.add(Line.from(current));
                    current = new ArrayList<>();
                    used = 0;
                }
                current.add(Span.styled(word, span.style()));
                used += length;
            }
        }
        if (!current.isEmpty() || rows.isEmpty()) {
            rows.add(Line.from(current));
        }
        return rows;
    }

    /** The title editor: one line of text, scrolled sideways so the cursor stays in view. */
    private Element titleDialog(PullPopup.Title title, int number, Optional<AppState.OpenRepo.Note> note, int width) {
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(line(" New title for #" + number, theme.label())));
        rows.add(lineElement(cursorLine(" ", title, readerTextWidth(width) - 1)));
        rows.add(lineElement(note.map(this::noteLine).orElse(Line.empty())));
        rows.add(lineElement(line(" enter done, then enter again to rename · esc cancel", theme.label())));
        return popup(" Edit title ", rows).width(readerWidth(width)).length(rows.size() + 2);
    }

    /**
     * The description editor. The header says when the text differs from GitHub's.
     */
    private Element bodyDialog(
            PullPopup.Body body,
            int number,
            Optional<AppState.OpenRepo.Note> note,
            Optional<Completion.Offer> offer,
            int width,
            int height) {
        TextEdit edit = body.edit();
        Line footer = body.discarding()
                ? warningLine("Esc again drops your edits; ctrl+s keeps them")
                : line(" ctrl+s done, then enter to save · enter new line · esc cancel", theme.label());
        if (note.isPresent()) footer = noteLine(note.get());
        String what = body.comment()
                .map(comment -> (comment.inline() ? " Your diff comment on #" : " Your comment on #") + number)
                .orElse(" Description of #" + number);
        return textDialog(
                body.comment().isPresent() ? " Edit comment " : " Edit description ",
                what + " · line " + (edit.row() + 1) + " of " + edit.lines().size()
                        + (body.changed() ? " · edited" : ""),
                edit,
                choiceLines(offer, body.completion(), width),
                replyKeys(body.completion()).orElse(footer),
                width,
                height);
    }

    /**
     * The comment composer, laid out as the description editor. A reply names whom it answers. The footer shows why
     * the comment was not posted, until the next key.
     */
    private Element composeDialog(
            PullPopup.Compose compose,
            int number,
            Optional<AppState.OpenRepo.Note> noteShown,
            CommentText.Links links,
            Optional<Completion.Offer> offer,
            int width,
            int height) {
        TextEdit edit = compose.edit();
        String what = compose.replyTo()
                .map(author -> " Reply to " + author + " on #" + number)
                .orElse(" New comment on #" + number);
        if (compose.followUp()) {
            what = " ✦ Copilot cloud · PR #" + number + " · visible PR comment";
        }
        Line footer;
        if (compose.discarding()) {
            footer = warningLine("Esc again drops your comment; ctrl+s keeps it");
        } else if (noteShown.filter(note -> !note.ok()).isPresent()) {
            footer = Line.from(
                    Span.styled(" ✗ ", Style.EMPTY.fg(theme.error()).bold()),
                    Span.raw(noteShown.get().text()));
        } else if (compose.previewing()) {
            footer = line(" ctrl+p source · ctrl+s done, then enter to post", theme.label());
        } else {
            String keys = " ctrl+s done, enter posts · ctrl+p preview · ctrl+r replies · esc cancel";
            footer = line(
                    CharWidth.of(keys) <= readerTextWidth(width)
                            ? keys
                            : " ctrl+s done, then enter to post · ctrl+p preview · esc cancel",
                    theme.label());
        }
        if (compose.previewing()) {
            return previewDialog(compose, what, links, footer, width, height);
        }
        return textDialog(
                compose.replyTo().isPresent() ? " Reply " : " Comment ",
                what + " · line " + (edit.row() + 1) + " of " + edit.lines().size() + " · Markdown",
                edit,
                choiceLines(offer, compose.completion(), width),
                replyKeys(compose.completion()).orElse(footer),
                width,
                height);
    }

    /**
     * The comment as it will read once posted, laid out by {@link CommentText} as the conversation lays it out, from
     * the row Ctrl+P and the arrows chose.
     */
    private Element previewDialog(
            PullPopup.Compose compose, String what, CommentText.Links links, Line footer, int width, int height) {
        List<CommentText.Row> rows = CommentText.layout(compose.edit().text(), readerTextWidth(width), links);
        int visible = readerRows(height);
        int start = Clamp.to(compose.preview().orElse(0), rows.size() - visible);
        int end = Math.min(rows.size(), start + visible);
        String position = rows.size() > visible ? " · lines %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
        List<Line> text = new ArrayList<>();
        if (rows.isEmpty()) {
            text.add(line(" Nothing to preview yet.", theme.label()));
        }
        for (CommentText.Row row : rows.subList(start, end)) {
            text.add(indented(rowSpans(row)));
        }
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(line(what + " · preview" + position, theme.label())));
        elements.add(lines(text));
        elements.add(lineElement(footer));
        return popup(compose.replyTo().isPresent() ? " Reply " : " Comment ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /**
     * The mentions or references offered for the word under the cursor, at most {@link Completion#ROWS}, the chosen one
     * reversed, with a rule above them. A list still read or unreadable says so.
     */
    private List<Line> choiceLines(Optional<Completion.Offer> offer, Completion completion, int width) {
        if (completion.replies().open()) {
            return replyLines(completion.replies(), Math.max(1, bodyTextWidth(width)));
        }
        if (offer.isEmpty()) {
            return List.of();
        }
        int room = Math.max(1, bodyTextWidth(width));
        List<Line> rows = new ArrayList<>();
        rows.add(line(" " + "─".repeat(room), theme.label()));
        List<Completion.Choice> choices = offer.get().choices();
        int cursor = Math.min(completion.cursor(), Math.max(0, choices.size() - 1));
        int start = windowStart(choices.size(), cursor, Completion.ROWS);
        for (int index = start; index < Math.min(choices.size(), start + Completion.ROWS); index++) {
            Completion.Choice choice = choices.get(index);
            String label = choice.label();
            String detail = fit(choice.detail(), Math.max(0, room - CharWidth.of(label) - 3))
                    .stripTrailing();
            if (index == cursor) {
                rows.add(Line.from(
                        Span.raw(" "),
                        Span.styled(fit(label + "  " + detail, Math.max(1, room - 1)), theme.selected())));
            } else {
                rows.add(Line.from(
                        Span.raw(" "),
                        Span.styled(label, Style.EMPTY.bold()),
                        Span.styled("  " + detail, theme.label())));
            }
        }
        if (offer.get().failure().isPresent()) {
            rows.add(Line.from(
                    Span.styled(" ✗ ", Style.EMPTY.fg(theme.error()).bold()),
                    Span.raw(offer.get().failure().get())));
        } else if (offer.get().reading()) {
            rows.add(line(
                    offer.get().word().sign() == '@'
                            ? " Reading the assignable users…"
                            : choices.isEmpty()
                                    ? " Reading the issues and pull requests…"
                                    : " Looking for more on GitHub…",
                    theme.label()));
        }
        return rows;
    }

    /** The keys of the open saved replies, in place of the editor's own on its last row. */
    private Optional<Line> replyKeys(Completion completion) {
        SavedReplies replies = completion.replies();
        if (!replies.open()) {
            return Optional.empty();
        }
        return Optional.of(line(
                replies.chosen().isPresent()
                        ? " enter insert · ↑↓ choose · type filter · esc close"
                        : " esc close list",
                theme.label()));
    }

    /** The saved replies under a rule that shows the filter: each title, then the start of its text. */
    private List<Line> replyLines(SavedReplies replies, int room) {
        List<Line> rows = new ArrayList<>();
        String heading = "── Saved replies"
                + (replies.filter().isEmpty() ? "" : " · " + typedText(replies.filter(), true, room - 21)) + " ";
        rows.add(line(
                " " + fit(heading, room).stripTrailing() + " " + "─".repeat(Math.max(0, room - CharWidth.of(heading))),
                theme.label()));
        List<SavedReply> shown = replies.shown();
        if (replies.failure().isPresent()) {
            Span mark = Span.styled(" ✗ ", Style.EMPTY.fg(theme.error()).bold());
            for (Line row : wrap(Line.from(Span.raw(replies.failure().get())), room - 3)) {
                List<Span> spans = new ArrayList<>(row.spans());
                spans.addFirst(rows.size() == 1 ? mark : Span.raw("   "));
                rows.add(Line.from(spans));
            }
        } else if (replies.read().isEmpty()) {
            rows.add(line(" Reading your saved replies…", theme.label()));
        } else if (shown.isEmpty()) {
            rows.add(line(
                    replies.filter().isEmpty()
                            ? " You have none: write them at github.com/settings/replies"
                            : " No saved reply matches",
                    theme.label()));
        }
        int start = windowStart(shown.size(), replies.cursor(), Completion.ROWS);
        for (int index = start; index < Math.min(shown.size(), start + Completion.ROWS); index++) {
            SavedReply reply = shown.get(index);
            rows.add(choiceLine(reply.title(), reply.body(), index == replies.cursor(), room));
        }
        return rows;
    }

    Line warningLine(String message) {
        return Line.from(Span.styled(" ! ", Style.EMPTY.fg(theme.warning()).bold()), Span.raw(message));
    }

    /**
     * A multi-line editor: the text wrapped to the popup, the cursor's cell reversed, and the cursor's row kept in
     * view. Each line keeps its Markdown as typed.
     */
    private Element textDialog(String title, String header, TextEdit edit, Line footer, int width, int height) {
        return textDialog(title, header, edit, List.of(), footer, width, height);
    }

    /** A multi-line editor with the mentions or references offered for the word typed under its text. */
    private Element textDialog(
            String title, String header, TextEdit edit, List<Line> choices, Line footer, int width, int height) {
        EditorRows editor = editorRows(edit, bodyTextWidth(width), true);
        // The choices take rows from the text, never all of them: the cursor's row stays in view
        List<Line> offered = choices.subList(0, Math.min(choices.size(), Math.max(0, readerRows(height) - 2)));
        int visible = Math.max(1, readerRows(height) - 1 - offered.size());
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(line(header, theme.label())));
        elements.add(lines(window(editor.rows(), editor.cursorRow(), visible)));
        if (!offered.isEmpty()) {
            elements.add(lines(offered, offered.size()));
        }
        elements.add(lineElement(footer));
        return popup(title, elements).width(readerWidth(width)).length(height - 2);
    }

    /** The rows of a text being edited, wrapped at {@code room}, and the row of its cursor. */
    record EditorRows(List<Line> rows, int cursorRow) {}

    /**
     * The text wrapped to {@code room} columns, the cursor's cell reversed when {@code cursor} is set. Without it, the
     * text shows from its start, as another field has the keys.
     */
    EditorRows editorRows(TextEdit edit, int room, boolean cursor) {
        List<Line> rows = new ArrayList<>();
        int cursorRow = 0;
        for (int index = 0; index < edit.lines().size(); index++) {
            String text = edit.lines().get(index);
            List<Integer> starts = TextEdit.starts(text, room);
            int cursorChunk = cursor && index == edit.row() ? TextEdit.chunkOf(starts, edit.column()) : -1;
            for (int chunk = 0; chunk < starts.size(); chunk++) {
                int start = starts.get(chunk);
                int end = chunk + 1 < starts.size() ? starts.get(chunk + 1) : text.length();
                String part = text.substring(start, end);
                if (chunk != cursorChunk) {
                    rows.add(Line.from(Span.raw(" "), Span.raw(part)));
                    continue;
                }
                cursorRow = rows.size();
                int at = edit.column() - start;
                String under = at < part.length() ? part.substring(at, part.offsetByCodePoints(at, 1)) : " ";
                rows.add(Line.from(
                        Span.raw(" "),
                        Span.raw(part.substring(0, at)),
                        Span.styled(under, theme.selected()),
                        Span.raw(at < part.length() ? part.substring(at + under.length()) : "")));
            }
        }
        return new EditorRows(rows, cursorRow);
    }

    /** Rows of description in the new issue editor: the comment composer's, less the title and its label. */
    static int newIssueRows(int height) {
        return Math.max(1, readerRows(height) - 2);
    }

    /**
     * The new issue popup: the template chooser while no template is chosen, then the editor, its title above the
     * description.
     */
    private Element newIssueDialog(
            RepoPopup.NewIssue issue, RepoRef repo, Optional<Completion.Offer> offer, int width, int height) {
        if (issue.preview().isPresent()) {
            var draft = issue.draft().get();
            var preview = new PullPopup.Compose(Optional.empty(), "", draft.body(), false, issue.preview());
            return previewDialog(
                    preview,
                    draft.title().text(),
                    CommentText.Links.in(repo.fullName()),
                    line(" ctrl+p source · ctrl+s review", theme.label()),
                    width,
                    height);
        }
        return issue.draft().isPresent()
                ? draftDialog(issue, issue.draft().get(), repo, offer, width, height)
                : templateDialog(issue, repo, width, height);
    }

    private static String newIssueTitle(RepoPopup.NewIssue issue, RepoRef repo) {
        if (issue.destination().isPresent()) return "New discussion in " + repo.fullName();
        return issue.parent()
                .map(parent -> "New sub-issue of #" + parent + " in " + repo.fullName())
                .orElse("New issue in " + repo.fullName());
    }

    /** One row per template, then the blank issue and the contact links, each with its description beside it. */
    private Element templateDialog(RepoPopup.NewIssue issue, RepoRef repo, int width, int height) {
        int inner = readerTextWidth(width);
        List<Element> rows = new ArrayList<>();
        issue.templates()
                .filter(templates -> !templates.source().equalsIgnoreCase(repo.fullName()))
                .ifPresent(
                        templates -> rows.add(lineElement(line(" Templates of " + templates.source(), theme.label()))));
        issue.failure().ifPresent(message -> rows.add(lineElement(padded(failure(message)))));
        if (issue.loading()) {
            rows.add(lineElement(padded(
                    pending(issue.destination().isPresent() ? "Reading categories" : "Reading the issue templates"))));
        } else {
            List<Line> lines = new ArrayList<>();
            int cursor = issue.clampedCursor();
            int index = 0;
            for (IssueTemplate template : issue.choices()) {
                String about = template.isBlank() ? "Start from nothing" : template.about();
                lines.add(choiceLine(template.name(), about, index == cursor, inner));
                index++;
            }
            for (IssueTemplates.Link link : issue.links()) {
                lines.add(choiceLine("↗ " + link.name(), link.about(), index == cursor, inner));
                index++;
            }
            int visible = Math.max(1, height - 2 - 2 - rows.size() - 2);
            window(lines, cursor, visible).forEach(row -> rows.add(lineElement(row)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(chooseKeys(issue.destination().isPresent() ? "category" : "template", "select")));
        return popup(" " + newIssueTitle(issue, repo) + " ", rows)
                .width(readerWidth(width))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    private Line choiceLine(String name, String about, boolean selected, int inner) {
        String shownName = fit(name, Math.max(8, inner / 2)).stripTrailing();
        int left = inner - 2 - CharWidth.of(shownName) - 3;
        List<Span> spans = new ArrayList<>();
        spans.add(marker(selected));
        spans.add(Span.styled(shownName, Style.EMPTY.bold()));
        if (!about.isBlank() && left > 4) {
            spans.add(Span.styled(
                    " · " + fit(about.replaceAll("\\s+", " "), left).stripTrailing(), theme.label()));
        }
        return selectable(spans, selected, inner);
    }

    /** The editor of a new issue: the title on one line, then the description as the comment composer shows it. */
    private Element draftDialog(
            RepoPopup.NewIssue issue,
            RepoPopup.NewIssue.Draft draft,
            RepoRef repo,
            Optional<Completion.Offer> offer,
            int width,
            int height) {
        int room = bodyTextWidth(width);
        List<Line> choices = draft.onTitle() ? List.of() : choiceLines(offer, draft.completion(), width);
        // The choices take rows from the description, never all of them: the cursor's row stays in view
        List<Line> offered = choices.subList(0, Math.min(choices.size(), Math.max(0, newIssueRows(height) - 1)));
        EditorRows body = editorRows(draft.body(), room, !draft.onTitle());
        List<String> about = new ArrayList<>();
        about.add("line " + (draft.body().row() + 1) + " of "
                + draft.body().lines().size());
        about.addAll(draft.extras());
        Line footer;
        if (issue.running().isPresent()) {
            footer =
                    padded(pending(issue.destination().isPresent() ? "Creating the discussion" : "Creating the issue"));
        } else if (draft.discarding()) {
            footer = warningLine(
                    issue.destination().isPresent()
                            ? "Esc again drops your discussion"
                            : "Esc again drops your issue; ctrl+s keeps it");
        } else if (issue.note().isPresent()) {
            footer = Line.from(
                    Span.styled(" ✗ ", Style.EMPTY.fg(theme.error()).bold()),
                    Span.raw(issue.note().get()));
        } else {
            footer = line(" ctrl+s done, then enter to create · tab title or text · esc back", theme.label());
        }
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(
                line(" Title", draft.onTitle() ? Style.EMPTY.fg(theme.accent()).bold() : theme.label())));
        elements.add(lineElement(titleLine(draft.title(), room, draft.onTitle())));
        elements.add(lineElement(line(
                " Description · " + String.join(" · ", about),
                draft.onTitle() ? theme.label() : Style.EMPTY.fg(theme.accent()).bold())));
        elements.add(lines(window(body.rows(), body.cursorRow(), Math.max(1, newIssueRows(height) - offered.size()))));
        if (!offered.isEmpty()) {
            elements.add(lines(offered, offered.size()));
        }
        elements.add(lineElement(replyKeys(draft.completion()).orElse(footer)));
        String name = draft.template().isBlank() ? "" : " · " + draft.template().name();
        return popup(" " + newIssueTitle(issue, repo) + name + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    private Element rewriteDialog(RepoPopup.Rewrite r, int width, int height) {
        List<Element> rows = new ArrayList<>();
        Style red = Style.EMPTY.fg(theme.error());
        r.lease()
                .ifPresentOrElse(
                        lease -> {
                            rows.add(lineElement(line(
                                    " " + lease.remote() + "/" + lease.branch() + " will lose these commits:",
                                    red.bold())));
                            lease.lost().stream()
                                    .skip(r.offset())
                                    .limit(Math.max(1, height - 6))
                                    .forEach(text -> rows.add(lineElement(line(" " + text, red))));
                            rows.add(lineElement(line(
                                    r.pushing() ? " Pushing…" : " enter push with lease · ↑↓ scroll · esc cancel",
                                    theme.label())));
                        },
                        () -> rows.add(lineElement(line(" Checking branch history…", theme.label()))));
        return popup(" Push with lease? ", rows)
                .borderColor(theme.error())
                .width(readerWidth(width))
                .length(rows.size() + 2);
    }

    private Element discardDialog(RepoPopup.Discard plan, int width, int height) {
        Style red = Style.EMPTY.fg(theme.error());
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(line(" This cannot be undone.", red.bold())));
        int start = Math.min(plan.offset(), plan.last(height));
        for (String path :
                plan.paths().subList(start, Math.min(plan.paths().size(), start + Math.max(1, height - 6)))) {
            String action = switch (plan.status().files().get(path)) {
                case UNTRACKED -> "Delete ";
                case ADDED -> "Unstage and delete ";
                case RENAMED -> "Restore " + plan.status().origins().get(path) + " from HEAD, remove ";
                default -> "Restore from HEAD ";
            };
            rows.add(lineElement(line(" " + action + path, red)));
        }
        rows.add(lineElement(line(
                plan.running().isPresent()
                        ? " Discarding…"
                        : " enter discard " + plural(String.valueOf(plan.paths().size()), "file")
                                + (plan.last(height) > 0 ? " · ↑↓ scroll" : "") + " · esc cancel",
                theme.label())));
        return popup(" Discard changes? ", rows)
                .borderColor(theme.error())
                .width(readerWidth(width))
                .length(rows.size() + 2);
    }

    /** The commit form: the subject on one line, the details under it, then the files that go in. */
    private Element commitDialog(RepoPopup.Commit commit, AppState.OpenRepo open, int width, int height) {
        int room = bodyTextWidth(width);
        RepoPopup.Message message = commit.message();
        boolean onTitle = commit.focus() == RepoPopup.Field.TITLE;
        List<Line> files = new ArrayList<>();
        Optional<GitStatus> git = open.git();
        List<String> shown = commit.paths().isEmpty() && commit.amend().isEmpty()
                ? git.map(status -> status.files().keySet().stream().sorted().toList())
                        .orElse(List.of())
                : commit.paths();
        int fileRows = Math.min(shown.size(), Math.max(1, (height - 14) / 3));
        for (String path : shown.subList(0, fileRows)) {
            String letter = git.flatMap(status -> status.change(path))
                    .map(FileChange::letter)
                    .orElse(" ");
            Style style = git.flatMap(status -> status.change(path))
                    .map(this::changeStyle)
                    .orElse(theme.label());
            files.add(Line.from(Span.raw(" "), Span.styled(letter, style), Span.raw(" " + fit(path, room - 3))));
        }
        if (shown.size() > fileRows) {
            files.add(line(" … " + (shown.size() - fileRows) + " more", theme.label()));
        }
        EditorRows body = editorRows(message.body(), room, commit.focus() == RepoPopup.Field.BODY);
        int bodyRows = Math.max(1, height - 2 - 7 - files.size() - 1);
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(
                line(" Message", onTitle ? Style.EMPTY.fg(theme.accent()).bold() : theme.label())));
        elements.add(lineElement(titleLine(message.title(), room, onTitle)));
        elements.add(lineElement(line(
                " Details",
                commit.focus() == RepoPopup.Field.BODY
                        ? Style.EMPTY.fg(theme.accent()).bold()
                        : theme.label())));
        elements.add(lines(window(body.rows(), body.cursorRow(), bodyRows)));
        elements.add(lineElement(line(
                (commit.focus() == RepoPopup.Field.AMEND ? " ▶ " : "   ")
                        + box(commit.amend().isPresent()) + "Amend the last commit",
                commit.focus() == RepoPopup.Field.AMEND
                        ? Style.EMPTY.fg(theme.accent()).bold()
                        : theme.label())));
        String which = commit.amend().isPresent() && commit.paths().isEmpty()
                ? " Message only"
                : commit.paths().isEmpty()
                        ? " Every change · " + plural(String.valueOf(commit.count()), "file")
                                + " (space in the tree marks some)"
                        : " Marked · " + plural(String.valueOf(commit.count()), "file");
        elements.add(lineElement(line(which, theme.label())));
        elements.add(lines(files, files.size()));
        elements.add(lineElement(formFooter(
                commit.running().isPresent(),
                "Committing",
                message.discarding(),
                commit.note(),
                " ctrl+s done · tab next · space toggle amend · esc back")));
        return popup(" Commit on " + commit.branch() + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** The new pull request form: the title, the description, where it goes and the branch it merges into. */
    private Element newPullDialog(RepoPopup.NewPull pull, Optional<Completion.Offer> offer, int width, int height) {
        int room = bodyTextWidth(width);
        String heading = " New pull request from " + pull.branch() + " ";
        if (!pull.writing() && !pull.proposed() && pull.running().isEmpty()) {
            Line state = pull.failure()
                    .map(message -> failure("Cannot start the pull request: " + message))
                    .orElseGet(() -> pending("Reading the template and the branches"));
            return dialog(heading, lineElement(padded(state)))
                    .rounded()
                    .borderColor(theme.accent())
                    .width(readerWidth(width))
                    .length(3);
        }
        RepoPopup.Message message = pull.message();
        RepoPopup.Field focus = pull.focus();
        EditorRows body = editorRows(message.body(), room, focus == RepoPopup.Field.BODY);
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(line(" Title", fieldStyle(focus == RepoPopup.Field.TITLE))));
        elements.add(lineElement(titleLine(message.title(), room, focus == RepoPopup.Field.TITLE)));
        elements.add(lineElement(line(
                " Description · line " + (message.body().row() + 1) + " of "
                        + message.body().lines().size(),
                fieldStyle(focus == RepoPopup.Field.BODY))));
        List<Line> choices =
                focus == RepoPopup.Field.BODY ? choiceLines(offer, message.completion(), width) : List.of();
        int bodyRows = Math.max(1, height - 2 - 8);
        // The choices take rows from the description, never all of them: the cursor's row stays in view
        List<Line> offered = choices.subList(0, Math.min(choices.size(), Math.max(0, bodyRows - 1)));
        elements.add(lines(window(body.rows(), body.cursorRow(), Math.max(1, bodyRows - offered.size()))));
        if (!offered.isEmpty()) {
            elements.add(lines(offered, offered.size()));
        }
        List<RepoPopup.NewPull.Target> targets = pull.targets().orElse(List.of());
        String into = pull.chosen().map(target -> target.repo().fullName()).orElse("");
        String others = targets.size() > 1 ? "  ← → " + (targets.size() - 1) + " other" : "";
        elements.add(lineElement(Line.from(
                Span.styled(" Into  ", fieldStyle(focus == RepoPopup.Field.TARGET)),
                Span.styled(into, Style.EMPTY.fg(theme.reference()).bold()),
                Span.styled(others, theme.label()))));
        List<Span> base = new ArrayList<>();
        base.add(Span.styled(" Base ", fieldStyle(focus == RepoPopup.Field.BASE)));
        base.addAll(titleLine(pull.base(), Math.max(8, room / 2), focus == RepoPopup.Field.BASE)
                .spans());
        base.add(Span.styled("  from " + pull.head(), theme.label()));
        elements.add(lineElement(Line.from(base)));
        Line footer = formFooter(
                pull.running().isPresent(),
                "Opening the pull request",
                message.discarding(),
                pull.note(),
                " ctrl+s done, then enter to open · tab next field · esc back");
        elements.add(lineElement(replyKeys(message.completion()).orElse(footer)));
        return popup(heading, elements).width(readerWidth(width)).length(height - 2);
    }

    private Style fieldStyle(boolean focused) {
        return focused ? Style.EMPTY.fg(theme.accent()).bold() : theme.label();
    }

    /** The last line of a form: what runs, the second Esc to drop edits, the last refusal, or the keys. */
    private Line formFooter(boolean running, String what, boolean discarding, Optional<String> note, String keys) {
        if (running) {
            return padded(pending(what));
        }
        if (discarding) {
            return warningLine("Esc again drops what you typed; ctrl+s keeps it");
        }
        if (note.isPresent()) {
            return Line.from(Span.styled(" ✗ ", Style.EMPTY.fg(theme.error()).bold()), Span.raw(note.get()));
        }
        return line(keys, theme.label());
    }

    /** A title on one line, scrolled sideways so the cursor stays in view; the cursor shows only with focus. */
    private Line titleLine(PullPopup.Title title, int room, boolean cursor) {
        if (!cursor) {
            String text = title.text().isEmpty() ? "" : fit(title.text(), room).stripTrailing();
            return Line.from(Span.raw(" "), Span.styled(text, Style.EMPTY.bold()));
        }
        return cursorLine(" ", title, room);
    }

    /** The way to delete the branches picked in the picker, while their deletion waits for Enter. */
    private static Optional<RepoPopup.Branches.Choice> deletionOf(AppState.OpenRepo open) {
        return open.work()
                .popup()
                .filter(RepoPopup.Branches.class::isInstance)
                .flatMap(popup -> ((RepoPopup.Branches) popup).deletion())
                .flatMap(RepoPopup.Branches.Deletion::selected);
    }

    /**
     * Under the question to delete branches: each branch and where it goes when there are several, the commits they
     * lose, and what a remote deletion does on GitHub.
     */
    private List<Line> deletionCautions(AppState.OpenRepo open) {
        List<Line> lines = new ArrayList<>();
        Optional<RepoPopup.Branches.Choice> choice = deletionOf(open);
        List<BranchDeletion> deletions =
                choice.map(RepoPopup.Branches.Choice::deletions).orElse(List.of());
        if (deletions.size() > 1) {
            int longest = deletions.stream()
                    .limit(6)
                    .mapToInt(deletion -> CharWidth.of(deletion.branch()))
                    .max()
                    .orElse(0);
            deletions.stream()
                    .limit(6)
                    .forEach(deletion -> lines.add(
                            line("  " + pad(deletion.branch(), longest + 1) + " " + deletion.where(), theme.label())));
            if (deletions.size() > 6) {
                lines.add(line("  … " + (deletions.size() - 6) + " more", theme.label()));
            }
        }
        int lost = open.work()
                .popup()
                .filter(RepoPopup.Branches.class::isInstance)
                .flatMap(popup -> ((RepoPopup.Branches) popup).deletion())
                .map(RepoPopup.Branches.Deletion::lostBySelected)
                .orElse(0);
        if (lost > 0) {
            lines.add(line(
                    "✗ Unmerged: work that is on no other branch or tag is lost.",
                    Style.EMPTY.fg(theme.error()).bold()));
        } else {
            lines.add(line("✓ Merged: the work stays on other branches.", Style.EMPTY.fg(theme.success())));
        }
        if (choice.flatMap(RepoPopup.Branches.Choice::remote).isPresent()) {
            lines.add(line(
                    deletions.size() == 1
                            ? "! An open pull request from this branch closes on GitHub."
                            : "! An open pull request from any of these branches closes on GitHub.",
                    Style.EMPTY.fg(theme.warning())));
        }
        return lines;
    }

    /** Where a branch lives, after its name in the picker: here, on remotes, and gone once its upstream is deleted. */
    private List<Span> branchPlaces(GitBranch branch, boolean current, List<String> remotes) {
        List<Span> places = new ArrayList<>();
        if (current) {
            places.add(Span.styled("current", Style.EMPTY.fg(theme.accent()).bold()));
        } else if (branch.worktree().isPresent()) {
            places.add(Span.styled("worktree", Style.EMPTY.fg(theme.worktreeBranch())));
        } else if (branch.local()) {
            places.add(Span.styled("local", Style.EMPTY.fg(theme.localBranch())));
        }
        branch.remotes()
                .forEach(remote ->
                        places.add(Span.styled(remote, Style.EMPTY.fg(theme.remote(remotes.indexOf(remote))))));
        List<Span> spans = new ArrayList<>();
        for (int index = 0; index < places.size(); index++) {
            spans.add(Span.styled(index == 0 ? " " : " · ", theme.label()));
            spans.add(places.get(index));
        }
        if (branch.gone()) {
            spans.add(Span.styled(" ! gone", Style.EMPTY.fg(theme.warning())));
        }
        return spans;
    }

    /**
     * Columns of text in the branch picker: 60 up to 80 columns, then three quarters of the screen, up to 120, so a
     * wide screen shows long names, the pull requests and every remote on one row.
     */
    static int branchPickerWidth(int width) {
        return Math.max(1, Math.min(width - 8, Math.max(60, Math.min(120, width * 3 / 4))));
    }

    /** A branch's pull request in its column: {@code #12 ◆ merged}, padded so the places after it line up. */
    private List<Span> branchPull(RepoPopup.Branches branches, GitBranch branch, int pullWidth) {
        Optional<BranchPull> pull = branches.pull(branch);
        if (pull.isEmpty()) {
            return List.of(Span.raw(" ".repeat(pullWidth)));
        }
        String label = pullLabel(pull.get());
        return List.of(
                Span.raw(" "),
                Span.styled(label, pullStyle(pull.get().state())),
                Span.raw(" ".repeat(Math.max(0, pullWidth - 1 - CharWidth.of(label)))));
    }

    /** A pull request's number and state, with a symbol so it reads without colour. */
    private static String pullLabel(BranchPull pull) {
        return "#" + pull.number() + " "
                + switch (pull.state()) {
                    case MERGED -> "◆ merged";
                    case OPEN -> "● open";
                    case CLOSED -> "✗ closed";
                };
    }

    private Style pullStyle(WorkItem.State state) {
        return switch (state) {
            case MERGED -> Style.EMPTY.fg(theme.merged());
            case OPEN -> Style.EMPTY.fg(theme.success());
            case CLOSED -> theme.label();
        };
    }

    /**
     * Three rows on the branch under the cursor, under a rule: its latest pull request, where it went and when, and whether the branch
     * moved since; or why there is nothing to say.
     */
    private List<Line> branchAbout(RepoPopup.Branches branches, RepoRef repo, int inner, Instant now) {
        RepoPopup.Branches.Pulls pulls = branches.pulls();
        Optional<GitBranch> selected = branches.selected();
        Optional<BranchPull> pull = selected.flatMap(branches::pull);
        Line rule = line(" " + "─".repeat(Math.max(0, inner - 1)), Style.EMPTY.fg(theme.border()));
        if (pull.isEmpty()) {
            Line said;
            if (selected.isEmpty()) {
                said = line("", theme.label());
            } else if (pulls.failure().isPresent()) {
                said = line(
                        fit(" Cannot read the pull requests: " + pulls.failure().get(), inner),
                        Style.EMPTY.fg(theme.warning()));
            } else if (!pulls.known(selected.get().name())) {
                said = pulls.reading() ? pending("Asking GitHub for the pull requests") : line("", theme.label());
            } else {
                said = line(" No pull request from this branch.", theme.label());
            }
            return List.of(rule, said, line("", theme.label()));
        }
        BranchPull found = pull.get();
        String number = "#" + found.number() + " ";
        Line title = Line.from(
                Span.styled(" " + number, pullStyle(found.state()).bold()),
                Span.styled(fit(found.title(), Math.max(4, inner - 1 - CharWidth.of(number))), Style.EMPTY.bold()));
        List<Span> facts = new ArrayList<>();
        String when = ago(found.at(), now);
        String where = found.repo().equals(repo) ? "" : " in " + found.repo().fullName();
        facts.add(Span.styled(
                " "
                        + switch (found.state()) {
                            case MERGED -> "merged into " + found.base() + where + " " + when;
                            case CLOSED -> "closed unmerged" + where + " " + when;
                            case OPEN -> "open into " + found.base() + where + ", opened " + when;
                        },
                theme.label()));
        selected.flatMap(GitBranch::tip).ifPresent(tip -> {
            if (found.state() == WorkItem.State.OPEN) {
                return;
            }
            facts.add(Span.styled(" · ", theme.label()));
            facts.add(
                    found.sameHead(tip)
                            ? Span.styled("✓ nothing new since", Style.EMPTY.fg(theme.success()))
                            : Span.styled("! commits differ since", Style.EMPTY.fg(theme.warning())));
        });
        return List.of(rule, title, Line.from(facts));
    }

    /** The ways to delete one or more branches, each with the commits it would lose once git has counted them. */
    private Element deletionDialog(RepoPopup.Branches.Deletion deletion, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 60);
        List<Element> rows = new ArrayList<>();
        List<String> names = deletion.branches().stream().map(GitBranch::name).toList();
        boolean several = names.size() > 1;
        String label = several ? " " + names.size() + " branches  " : " branch  ";
        rows.add(lineElement(Line.from(
                Span.styled(label, theme.label()),
                Span.styled(
                        fit(String.join(", ", names), Math.max(4, inner - label.length() - 1)),
                        Style.EMPTY.fg(theme.reference()).bold()))));
        deletion.failure().ifPresent(message -> rows.add(lineElement(failure(message))));
        // A branch another worktree holds keeps its local branch: say how to free it
        deletion.branches().stream()
                .filter(branch -> branch.worktree().isPresent())
                .limit(3)
                .forEach(branch -> {
                    rows.add(lineElement(line(
                            " ! " + branch.name() + " is in a worktree: remove it to delete it here",
                            Style.EMPTY.fg(theme.warning()))));
                    rows.add(lineElement(line("   " + branch.worktreeRemoval().orElseThrow(), theme.label())));
                });
        deletion.kept()
                .forEach(kept -> wrap(
                                line("! " + kept.name() + " stays: " + kept.why(), Style.EMPTY.fg(theme.warning())),
                                inner - 1)
                        .forEach(row -> rows.add(lineElement(padded(row)))));
        if (deletion.choices().isEmpty()) {
            rows.add(lineElement(line(" Nothing to delete.", theme.label())));
        } else {
            if (deletion.lost().isEmpty() && deletion.failure().isEmpty()) {
                rows.add(lineElement(pending("Asking git whether the work is merged")));
            }
            List<Line> lines = new ArrayList<>();
            int cursor = deletion.clampedCursor();
            for (int index = 0; index < deletion.choices().size(); index++) {
                RepoPopup.Branches.Choice choice = deletion.choices().get(index);
                List<Span> spans =
                        new ArrayList<>(List.of(marker(index == cursor), Span.raw("Delete " + choice.where())));
                if (several) {
                    spans.add(Span.styled(" · " + choice.deletions().size() + " branches", theme.label()));
                }
                if (deletion.lost().isPresent()) {
                    spans.add(
                            deletion.lost().get().get(index) > 0
                                    ? Span.styled("  ✗ unmerged", Style.EMPTY.fg(theme.error()))
                                    : Span.styled("  ✓ merged", Style.EMPTY.fg(theme.success())));
                }
                lines.add(selectable(spans, index == cursor, inner));
            }
            window(lines, cursor, Math.max(1, readerRows(height) - 2)).forEach(row -> rows.add(lineElement(row)));
        }
        rows.add(lineElement(line(" enter delete, after a confirmation · esc back", theme.label())));
        return dialog(several ? " Delete branches " : " Delete a branch ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.error())
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /** The branch picker: the filter as typed, then the branches that match it, the current one marked. */
    private Element branchDialog(
            RepoPopup.Branches branches,
            AgentState agents,
            AppState.OpenRepo open,
            int width,
            int height,
            Instant now) {
        if (branches.deletion().isPresent()) {
            return deletionDialog(branches.deletion().get(), width, height);
        }
        Map<String, AgentQuestion> there = agents.onBranches(branches.folders());
        int agentWidth = there.isEmpty()
                ? 0
                : agentColumn(branches.shown().stream()
                        .map(branch -> there.get(branch.name()))
                        .filter(Objects::nonNull));
        // The agents' column comes on top, as far as the screen allows: the names keep their room
        int inner = Math.max(1, Math.min(width - 8, branchPickerWidth(width) + agentWidth));
        List<Element> rows = new ArrayList<>();
        List<Span> filter = new ArrayList<>(List.of(
                Span.styled(" branch  ", theme.label()),
                Span.styled(
                        typedText(branches.filter(), true, inner - 10),
                        Style.EMPTY.fg(theme.accent()).bold())));
        // The qualifiers follow the filter, as a list's do, once the branches name their remotes
        if (branches.branches().isPresent()) {
            List<String> suggestions = FilterQuery.suggestions(branches.filter(), branches.qualifiers());
            if (!suggestions.isEmpty()) {
                filter.add(Span.styled("  " + String.join(" ", suggestions), theme.label()));
            }
        }
        rows.add(lineElement(Line.from(filter)));
        // Once GitHub is asked, three rows under the list tell the pull request of the branch under the cursor
        boolean about = branches.pulls().requestId() != 0 && branches.rows() > 0;
        List<Line> refused =
                branches.failure().map(message -> wrap(failure(message), inner)).orElse(List.of());
        int visible = Math.max(1, readerRows(height) - 1 - (about ? 3 : 0) - Math.max(0, refused.size() - 1));
        refused.forEach(row -> rows.add(lineElement(row)));
        if (branches.branches().isEmpty()) {
            if (branches.failure().isEmpty()) {
                rows.add(lineElement(pending("Asking git for the branches")));
            }
        } else if (branches.rows() == 0) {
            rows.add(lineElement(line(" No branch matches.", theme.label())));
        } else {
            List<Line> lines = new ArrayList<>();
            List<GitBranch> shown = branches.shown();
            int cursor = branches.clampedCursor();
            // The names take what they need, up to a share that leaves room to say where each branch lives
            int longest = shown.stream()
                    .mapToInt(branch -> CharWidth.of(branch.name()))
                    .max()
                    .orElse(0);
            boolean marks = !branches.marked().isEmpty();
            int pullWidth = shown.stream()
                    .flatMap(branch -> branches.pull(branch).stream())
                    .mapToInt(pull -> CharWidth.of(pullLabel(pull)) + 1)
                    .max()
                    .orElse(0);
            List<String> remotes = branches.remotes();
            int nameWidth = Math.max(
                    4, Math.min(longest + 1, inner - 26 - (marks ? CHECKBOX_WIDTH : 0) - pullWidth - agentWidth));
            // Only the rows that fit are laid out: a clone may have thousands of branches
            int start = windowStart(branches.rows(), cursor, visible);
            int end = Math.min(branches.rows(), start + visible);
            for (int index = start; index < Math.min(end, shown.size()); index++) {
                GitBranch branch = shown.get(index);
                boolean current = branch.name().equals(branches.current());
                List<Span> spans = new ArrayList<>(List.of(marker(index == cursor)));
                // Once a branch is marked, every row keeps a column for the box so the names stay aligned
                if (marks) {
                    boolean deletable =
                            RepoPlan.deleteBranchRefusal(open, branch).isEmpty()
                                    && Optional.ofNullable(there.get(branch.name()))
                                            .flatMap(AgentState::keeps)
                                            .isEmpty();
                    spans.add(checkbox(branches.marked().contains(branch.name()), deletable));
                }
                spans.add(Span.raw(fit(branch.name(), nameWidth)));
                if (agentWidth > 0) {
                    spans.add(Span.raw(" "));
                    spans.add(agentState(Optional.ofNullable(there.get(branch.name())), agentWidth - 1));
                }
                if (pullWidth > 0) {
                    spans.addAll(branchPull(branches, branch, pullWidth));
                }
                spans.addAll(branchPlaces(branch, current, remotes));
                lines.add(selectable(spans, index == cursor, inner));
            }
            branches.newName()
                    .filter(name -> end > shown.size())
                    .ifPresent(name -> lines.add(selectable(
                            List.of(
                                    marker(branches.onNew()),
                                    Span.styled("+ new branch ", Style.EMPTY.fg(theme.success())),
                                    Span.styled(fit(name, Math.max(4, inner - 18)), Style.EMPTY.bold())),
                            branches.onNew(),
                            inner)));
            lines.forEach(row -> rows.add(lineElement(row)));
            if (about) {
                branchAbout(branches, open.repo(), inner, now).forEach(row -> rows.add(lineElement(row)));
            }
        }
        rows.add(lineElement(line(
                branches.onNew()
                        ? " enter create · esc clear, then close"
                        : branches.marked().isEmpty()
                                ? " enter switch · space mark · del delete · esc close"
                                : " space mark · del delete "
                                        + branches.marked().size() + " marked · esc close",
                theme.label())));
        return popup(" Switch, create or delete a branch ", rows)
                .width(Math.min(width - 4, inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /**
     * The branches on GitHub, the most recently committed first, each with how far it is ahead of and behind the
     * default branch. A typed name no branch read has is offered too, as GitHub may have it past them. Picking a side of
     * a comparison, the tags follow the branches, and the counts against the default branch are left out.
     */
    private Element gitHubBranchesDialog(RepoPopup.GitHubBranches branches, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 60);
        Optional<RepoPopup.Comparing> comparing = branches.comparing();
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(Line.from(
                Span.styled(comparing.isPresent() ? " ref  " : " branch  ", theme.label()),
                Span.styled(
                        typedText(branches.filter(), true, inner - 10),
                        Style.EMPTY.fg(theme.accent()).bold()))));
        int visible = Math.max(1, readerRows(height) - 2);
        branches.failure().ifPresent(message -> rows.add(lineElement(failure(message))));
        if (branches.branches().isEmpty()) {
            if (branches.failure().isEmpty()) {
                rows.add(lineElement(pending("Asking GitHub for the branches")));
            }
        } else if (branches.rows() == 0) {
            String what = comparing.isPresent() ? "branch or tag" : "branch";
            String does = branches.pullPick().isPresent()
                    ? "chooses "
                    : comparing.isPresent() ? "compares " : branches.overview().isPresent() ? "shows " : "lists ";
            rows.add(lineElement(branches.typedName()
                    .map(name -> line(
                            " No " + what + " read matches: enter " + does + name + " if GitHub has it", theme.label()))
                    .orElseGet(() -> line(" No " + what + " matches.", theme.label()))));
        } else {
            List<Line> lines = new ArrayList<>();
            List<Branch> shown = branches.shown();
            Optional<Branch.Protection> rule = branches.selected().flatMap(Branch::protection);
            boolean protection = comparing.isEmpty()
                    && shown.stream().anyMatch(b -> b.protection().isPresent());
            if (protection) {
                visible = Math.max(1, visible - 3);
            }
            List<String> tags = branches.shownTags();
            int cursor = branches.clampedCursor();
            int longest = Stream.concat(shown.stream().map(Branch::name), tags.stream())
                    .mapToInt(CharWidth::of)
                    .max()
                    .orElse(0);
            int nameWidth = Math.max(4, Math.min(longest + 1, inner - 26));
            for (int index = 0; index < shown.size() + tags.size(); index++) {
                boolean tag = index >= shown.size();
                String name =
                        tag ? tags.get(index - shown.size()) : shown.get(index).name();
                List<Span> spans = new ArrayList<>(List.of(marker(index == cursor)));
                spans.add(Span.raw(fit(name, nameWidth)));
                if (tag) {
                    spans.add(Span.styled(" tag", theme.label()));
                } else if (comparing.isEmpty()) {
                    spans.add(Span.styled(" " + branchGap(shown.get(index), branches.defaultBranch()), theme.label()));
                } else if (name.equals(branches.defaultBranch())) {
                    spans.add(Span.styled(" default", theme.label()));
                }
                if (protection && !tag && shown.get(index).protection().isPresent()) {
                    spans.add(Span.styled(" · protected", theme.label()));
                }
                pickedSide(branches, name)
                        .ifPresent(side -> spans.add(Span.styled(" · " + side, Style.EMPTY.fg(theme.accent()))));
                lines.add(selectable(spans, index == cursor, inner));
            }
            window(lines, cursor, visible).forEach(row -> rows.add(lineElement(row)));
            if (protection) {
                rows.add(lineElement(line(
                        rule.map(r -> " Classic rule · " + r.pattern()).orElse(" No classic rule reported"),
                        theme.label())));
                rows.add(lineElement(line(
                        rule.map(r -> " Approvals: " + r.approvals() + (r.codeOwners() ? " + owners" : "")
                                        + " · Checks: " + (r.strict() ? "up to date" : r.checks() ? "required" : "off"))
                                .orElse(""),
                        theme.label())));
                rows.add(lineElement(line(
                        rule.map(r -> " Admins: " + (r.admins() ? "bound" : "exempt") + " · Force push: "
                                        + (r.forcePushes() ? "yes" : "no") + " · Delete: "
                                        + (r.deletions() ? "yes" : "no"))
                                .orElse(""),
                        theme.label())));
            }
            if (comparing.isPresent() && branches.tags().isEmpty()) {
                rows.add(lineElement(pending("Asking GitHub for the tags")));
            }
            if (branches.cut() != BranchClient.BranchPage.Cut.NOTHING) {
                // A very large repository has branches whose date is not read: a newer one may be missing
                String listed = branches.cut() == BranchClient.BranchPage.Cut.UNREAD
                        ? " Latest of the first " + BranchClient.BRANCH_PAGES * PullClient.PAGE_LIMIT
                        : " The " + PullClient.PAGE_LIMIT
                                + (comparing.isPresent() ? " latest of each only" : " latest only");
                rows.add(lineElement(line(
                        listed + ": type a full name to " + (comparing.isPresent() ? "compare" : "list") + " another",
                        theme.label())));
            }
        }
        boolean picking = branches.pullPick().isPresent();
        Optional<String> head = branches.pullPick().flatMap(RepoPopup.GitHubBranches.PullPick::head);
        String enter = picking
                ? "choose"
                : comparing.isPresent() ? "compare" : branches.overview().isPresent() ? "files" : "history";
        rows.add(lineElement(line(
                " enter " + enter + " · esc "
                        + (head.isPresent() || branches.back().isPresent() || comparing.isPresent() ? "back" : "close"),
                theme.label())));
        String title = picking
                ? head.map(name -> " Base branch for " + name + " ").orElse(" Head branch for new pull request ")
                : comparing
                        .map(side -> side.base()
                                ? " Base to compare " + side.other() + " with "
                                : " Head to compare with " + side.other() + " ")
                        .orElse(" Branches on GitHub ");
        return popup(title, rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /**
     * What the row of {@code name} is to the list on screen: the branch shown, or a side of the comparison being
     * picked.
     */
    private static Optional<String> pickedSide(RepoPopup.GitHubBranches branches, String name) {
        if (branches.comparing().isEmpty()) {
            return branches.current().filter(name::equals).map(_ -> "shown");
        }
        RepoPopup.Comparing comparing = branches.comparing().get();
        if (comparing.current().filter(name::equals).isPresent()) {
            return Optional.of(comparing.base() ? "base" : "head");
        }
        return comparing.other().equals(name) ? Optional.of(comparing.base() ? "head" : "base") : Optional.empty();
    }

    /** "Delete the tag v1.0 locally and on origin?", or the count of tags when there are several. */
    private static String tagDeletionQuestion(RepoPopup.Tags.Deletion deletion) {
        List<TagDeletion> deletions =
                deletion.selected().map(RepoPopup.Tags.Choice::deletions).orElse(List.of());
        String where = deletion.selected().map(RepoPopup.Tags.Choice::where).orElse("locally");
        return deletions.size() == 1
                ? "Delete the tag " + deletions.getFirst().tag() + " " + where + "?"
                : "Delete " + deletions.size() + " tags " + where + "?";
    }

    /**
     * Under the question to delete tags: each tag and where it goes when there are several, the releases a deletion on
     * the remote turns into drafts, and what git cannot bring back.
     */
    private List<Line> tagDeletionCautions(RepoPopup.Tags.Deletion deletion) {
        List<Line> lines = new ArrayList<>();
        Optional<RepoPopup.Tags.Choice> choice = deletion.selected();
        List<TagDeletion> deletions =
                choice.map(RepoPopup.Tags.Choice::deletions).orElse(List.of());
        if (deletions.size() > 1) {
            int longest = deletions.stream()
                    .limit(6)
                    .mapToInt(each -> CharWidth.of(each.tag()))
                    .max()
                    .orElse(0);
            deletions.stream()
                    .limit(6)
                    .forEach(each ->
                            lines.add(line("  " + pad(each.tag(), longest + 1) + " " + each.where(), theme.label())));
            if (deletions.size() > 6) {
                lines.add(line("  … " + (deletions.size() - 6) + " more", theme.label()));
            }
        }
        if (choice.flatMap(RepoPopup.Tags.Choice::remote).isEmpty()) {
            lines.add(line("✓ Local only: the remote keeps its tags.", Style.EMPTY.fg(theme.success())));
            return lines;
        }
        List<String> hit = deletion.releasesHit();
        if (!hit.isEmpty()) {
            lines.add(line(
                    hit.size() == 1
                            ? "✗ A release on GitHub uses " + hit.getFirst() + ": it turns into a draft."
                            : "✗ Releases on GitHub use " + String.join(", ", hit) + ": they turn into drafts.",
                    Style.EMPTY.fg(theme.error()).bold()));
        } else if (deletion.unchecked().isPresent()) {
            lines.add(line(
                    "! Cannot ask GitHub for the releases: "
                            + deletion.unchecked().get(),
                    Style.EMPTY.fg(theme.warning())));
        } else {
            lines.add(line("✓ No release on GitHub uses them.", Style.EMPTY.fg(theme.success())));
        }
        lines.add(line(
                "! A workflow or a release that follows the tag no longer finds it on the remote.",
                Style.EMPTY.fg(theme.warning())));
        return lines;
    }

    /** The ways to delete one or more tags of the clone, the remote's waiting for GitHub to say what releases use. */
    private Element tagDeletionDialog(RepoPopup.Tags.Deletion deletion, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 64);
        List<Element> rows = new ArrayList<>();
        List<String> names = deletion.tags().stream().map(Tag::name).toList();
        boolean several = names.size() > 1;
        String label = several ? " " + names.size() + " tags  " : " tag  ";
        rows.add(lineElement(Line.from(
                Span.styled(label, theme.label()),
                Span.styled(
                        fit(String.join(", ", names), Math.max(4, inner - label.length() - 1)),
                        Style.EMPTY.fg(theme.reference()).bold()))));
        if (!deletion.checked()) {
            rows.add(lineElement(pending("Asking GitHub which releases use them")));
        }
        List<Line> lines = new ArrayList<>();
        int cursor = deletion.clampedCursor();
        for (int index = 0; index < deletion.choices().size(); index++) {
            RepoPopup.Tags.Choice choice = deletion.choices().get(index);
            List<Span> spans = new ArrayList<>(List.of(marker(index == cursor), Span.raw("Delete " + choice.where())));
            if (several) {
                spans.add(Span.styled(" · " + choice.deletions().size() + " tags", theme.label()));
            }
            lines.add(selectable(spans, index == cursor, inner));
        }
        window(lines, cursor, Math.max(1, readerRows(height) - 2)).forEach(row -> rows.add(lineElement(row)));
        if (deletion.choices().size() == 1) {
            rows.add(lineElement(line(fit(" The remote has none of them: local only", inner), theme.label())));
        }
        rows.add(lineElement(line(" enter delete, after a confirmation · esc back", theme.label())));
        return dialog(several ? " Delete tags " : " Delete a tag ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.error())
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /**
     * The tags, the newest first, each with its commit, its age and, in a clone, whether the remote has it. A typed name
     * no tag has is offered as a new tag in a clone.
     */
    private Element tagsDialog(RepoPopup.Tags tags, int width, int height, Instant now) {
        if (tags.deletion().isPresent() && tags.running().isEmpty()) {
            return tagDeletionDialog(tags.deletion().get(), width, height);
        }
        int inner = Math.min(readerTextWidth(width), 64);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(Line.from(
                Span.styled(" tag  ", theme.label()),
                Span.styled(
                        typedText(tags.filter(), tags.typing(), inner - 7),
                        Style.EMPTY.fg(theme.accent()).bold()))));
        int visible = Math.max(1, readerRows(height) - 3);
        tags.failure().ifPresent(message -> rows.add(lineElement(failure(message))));
        if (tags.tags().isEmpty()) {
            if (tags.failure().isEmpty()) {
                rows.add(lineElement(pending(tags.local() ? "Asking git for the tags" : "Asking GitHub for the tags")));
            }
        } else if (tags.rows() == 0) {
            rows.add(lineElement(line(
                    tags.filter().isEmpty() ? " No tag yet: type a name to create one." : " No tag matches.",
                    theme.label())));
        } else {
            List<Line> lines = new ArrayList<>();
            List<Tag> shown = tags.shown();
            int cursor = tags.clampedCursor();
            int longest = shown.stream()
                    .mapToInt(tag -> CharWidth.of(tag.name()))
                    .max()
                    .orElse(0);
            boolean marks = !tags.marked().isEmpty();
            int nameWidth =
                    Math.max(4, Math.min(longest + 1, inner - (tags.local() ? 30 : 16) - (marks ? CHECKBOX_WIDTH : 0)));
            int start = windowStart(tags.rows(), cursor, visible);
            int end = Math.min(tags.rows(), start + visible);
            for (int index = start; index < Math.min(end, shown.size()); index++) {
                Tag tag = shown.get(index);
                List<Span> spans = new ArrayList<>(List.of(marker(index == cursor)));
                // Once a tag is marked, every row keeps a column for the box so the names stay aligned
                if (marks) {
                    spans.add(checkbox(tags.marked().contains(tag.name())));
                }
                spans.add(Span.raw(fit(tag.name(), nameWidth)));
                spans.add(Span.styled(" " + tag.shortCommit(), Style.EMPTY.fg(theme.reference())));
                spans.add(Span.styled(
                        " " + fit(tag.date().map(date -> age(date, now)).orElse(""), 4), theme.label()));
                tag.remote().ifPresent(remote -> spans.add(tagRemote(remote, tags.remote())));
                lines.add(selectable(spans, index == cursor, inner));
            }
            tags.newName()
                    .filter(name -> end > shown.size())
                    .ifPresent(name -> lines.add(selectable(
                            List.of(
                                    marker(tags.onNew()),
                                    Span.styled("+ new tag ", Style.EMPTY.fg(theme.success())),
                                    Span.styled(fit(name, Math.max(4, inner - 15)), Style.EMPTY.bold())),
                            tags.onNew(),
                            inner)));
            lines.forEach(row -> rows.add(lineElement(row)));
            if (tags.more()) {
                rows.add(lineElement(
                        line(" The " + PullClient.PAGE_LIMIT + " newest only: type to narrow them", theme.label())));
            }
        }
        String on = tags.target()
                .map(commit -> commit.shortSha() + " " + commit.headline())
                .orElse(tags.local() ? "the checked-out commit" : "the head of the default branch");
        rows.add(lineElement(line(fit(" New tags go on " + on, inner), theme.label())));
        tags.unreachable()
                .ifPresent(reason -> rows.add(
                        lineElement(line(fit(" Cannot read " + tags.remote() + ": " + reason, inner), theme.label()))));
        if (!tags.marked().isEmpty()) {
            rows.add(lineElement(line(" " + tags.marked().size() + " marked · del delete", theme.label())));
        }
        if (tags.running().isPresent()) {
            rows.add(lineElement(pending(
                    tags.deletion().isPresent()
                            ? "Deleting "
                                    + plural(
                                            String.valueOf(
                                                    tags.deletion().get().tags().size()),
                                            "tag")
                            : "Pushing " + tags.pushing().map(Tag::name).orElse("the tag"))));
        }
        tags.note().ifPresent(note -> wrap(noteLine(note), inner).forEach(row -> rows.add(lineElement(padded(row)))));
        return popup(tags.local() ? " Tags · push to " + tags.remote() + " " : " Tags on GitHub ", rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /** The tree's files found by the name typed, best first, with the letters that matched in the accent colour. */
    private Element findFileDialog(RepoPopup.FindFile find, int width, int height) {
        int inner = readerTextWidth(width);
        List<Element> rows = new ArrayList<>();
        FileFinder.Found found = find.found();
        String count = find.filter().isBlank()
                ? plural(String.valueOf(found.total()), "file")
                : found.total() + " of " + plural(String.valueOf(find.paths().size()), "file");
        rows.add(lineElement(Line.from(
                Span.styled(" file  ", theme.label()),
                Span.styled(
                        typedText(find.filter(), true, inner - 10 - CharWidth.of(count)),
                        Style.EMPTY.fg(theme.accent()).bold()),
                Span.styled("  " + count + (find.reading() ? " · reading more" : ""), theme.label()))));
        int visible = Math.max(1, readerRows(height) - 2);
        if (found.matches().isEmpty()) {
            rows.add(lineElement(line(" No file matches.", theme.label())));
        } else {
            List<Line> lines = new ArrayList<>();
            int cursor = find.clampedCursor();
            int start = windowStart(found.matches().size(), cursor, visible);
            int end = Math.min(found.matches().size(), start + visible);
            for (int index = start; index < end; index++) {
                FileFinder.Match match = found.matches().get(index);
                List<Span> spans = new ArrayList<>();
                spans.add(marker(index == cursor));
                spans.addAll(matchSpans(match, Math.max(4, inner - 2)));
                lines.add(selectable(spans, index == cursor, inner));
            }
            lines.forEach(row -> rows.add(lineElement(row)));
            if (found.total() > found.matches().size() && end == found.matches().size()) {
                rows.add(lineElement(line(
                        " … " + (found.total() - found.matches().size()) + " more: type more of the name",
                        theme.label())));
            }
        }
        return popup(" Find a file ", rows).width(readerWidth(width)).length(Math.min(height - 2, rows.size() + 2));
    }

    /** A path cut to {@code room} from its start, so the file's name stays, the matched letters in the accent. */
    private List<Span> matchSpans(FileFinder.Match match, int room) {
        String path = match.path();
        int cut = Math.max(0, path.length() - room);
        Set<Integer> matched = new HashSet<>(match.positions());
        List<Span> spans = new ArrayList<>();
        if (cut > 0) {
            spans.add(Span.styled("…", theme.label()));
            cut++;
        }
        StringBuilder run = new StringBuilder();
        boolean inMatch = false;
        for (int index = cut; index < path.length(); index++) {
            boolean here = matched.contains(index);
            if (here != inMatch && !run.isEmpty()) {
                spans.add(
                        inMatch
                                ? Span.styled(
                                        run.toString(),
                                        Style.EMPTY.fg(theme.accent()).bold())
                                : Span.raw(run.toString()));
                run.setLength(0);
            }
            inMatch = here;
            run.append(path.charAt(index));
        }
        if (!run.isEmpty()) {
            spans.add(
                    inMatch
                            ? Span.styled(
                                    run.toString(),
                                    Style.EMPTY.fg(theme.accent()).bold())
                            : Span.raw(run.toString()));
        }
        return spans;
    }

    /** The text searched in the clone's files, and the lines git found: the file and line, then the line itself. */
    private Element searchDialog(RepoPopup.Search search, int width, int height) {
        int inner = readerTextWidth(width);
        List<Element> rows = new ArrayList<>();
        List<GrepMatch> matches = search.matches();
        String status = search.found()
                .map(found -> "  " + (found.cut() ? "first " : "") + matches.size()
                        + (matches.size() == 1 ? " match" : " matches")
                        + (search.current() ? "" : " for " + search.searched().orElse("")))
                .orElse("");
        rows.add(lineElement(Line.from(
                Span.styled(" text  ", theme.label()),
                Span.styled(
                        typedText(search.query(), true, inner - 8 - CharWidth.of(status)),
                        Style.EMPTY.fg(theme.accent()).bold()),
                Span.styled(status, theme.label()))));
        int visible = Math.max(1, readerRows(height) - 3);
        if (search.failure().isPresent()) {
            rows.add(lineElement(failure(search.failure().get())));
        } else if (search.searching()) {
            rows.add(lineElement(pending("Searching the files of the clone")));
        } else if (search.searched().isEmpty()) {
            rows.add(lineElement(line(
                    " Type a text and press Enter: git searches the files, as typed, ignoring case unless it has a"
                            + " capital.",
                    theme.label())));
        } else if (matches.isEmpty()) {
            rows.add(lineElement(line(" No file holds this text.", theme.label())));
        } else {
            int cursor = search.clampedCursor();
            int start = windowStart(matches.size(), cursor, visible);
            int end = Math.min(matches.size(), start + visible);
            String typed = search.searched().orElse("");
            for (int index = start; index < end; index++) {
                GrepMatch match = matches.get(index);
                String where = match.path() + ":" + match.line() + "  ";
                String place = fit(where, Math.max(8, inner / 2));
                List<Span> spans = new ArrayList<>();
                spans.add(marker(index == cursor));
                spans.add(Span.styled(place, theme.label()));
                spans.addAll(foundSpans(match.text().strip(), typed, Math.max(4, inner - 2 - place.length())));
                rows.add(lineElement(selectable(spans, index == cursor, inner)));
            }
            if (search.found().map(GrepMatch.Found::cut).orElse(false) && end == matches.size()) {
                rows.add(lineElement(line(" … git found more: type more of the text", theme.label())));
            }
        }
        return popup(" Search the files ", rows)
                .width(readerWidth(width))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /** A line of a file with the text searched in bold accent, cut to {@code room}, tabs as spaces. */
    private List<Span> foundSpans(String text, String typed, int room) {
        String shown = fit(text.replace("\t", "    "), room);
        boolean ignoreCase = typed.equals(typed.toLowerCase(Locale.ROOT));
        String haystack = ignoreCase ? shown.toLowerCase(Locale.ROOT) : shown;
        String needle = ignoreCase ? typed.toLowerCase(Locale.ROOT) : typed;
        List<Span> spans = new ArrayList<>();
        int from = 0;
        int at = needle.isEmpty() || haystack.length() != shown.length() ? -1 : haystack.indexOf(needle);
        while (at >= 0) {
            if (at > from) {
                spans.add(Span.raw(shown.substring(from, at)));
            }
            spans.add(Span.styled(
                    shown.substring(at, at + needle.length()),
                    Style.EMPTY.fg(theme.accent()).bold()));
            from = at + needle.length();
            at = haystack.indexOf(needle, from);
        }
        if (from < shown.length()) {
            spans.add(Span.raw(shown.substring(from)));
        }
        return spans;
    }

    /** The topics of the repository, in GitHub's order. A typed name it lacks is offered as a new topic. */
    private Element topicsDialog(RepoPopup.Topics topics, RepoRef repo, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 64);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(Line.from(
                Span.styled(" topic  ", theme.label()),
                Span.styled(
                        typedText(topics.filter(), topics.typing(), inner - 9),
                        Style.EMPTY.fg(theme.accent()).bold()))));
        int visible = Math.max(1, readerRows(height) - 3);
        topics.failure().ifPresent(message -> rows.add(lineElement(failure(message))));
        if (topics.topics().isEmpty()) {
            if (topics.failure().isEmpty()) {
                rows.add(lineElement(pending("Asking GitHub for the topics")));
            }
        } else if (topics.rows() == 0) {
            rows.add(lineElement(line(
                    topics.filter().isEmpty() ? " No topic yet: type a name to add one." : " No topic matches.",
                    theme.label())));
        } else {
            List<Line> lines = new ArrayList<>();
            List<String> shown = topics.shown();
            int cursor = topics.clampedCursor();
            for (int index = 0; index < shown.size(); index++) {
                lines.add(selectable(
                        List.of(
                                marker(index == cursor),
                                Span.styled(fit(shown.get(index), Math.max(4, inner - 2)), referenceStyle())),
                        index == cursor,
                        inner));
            }
            topics.newName()
                    .ifPresent(name -> lines.add(selectable(
                            List.of(
                                    marker(topics.onNew()),
                                    Span.styled("+ add topic ", Style.EMPTY.fg(theme.success())),
                                    Span.styled(fit(name, Math.max(4, inner - 14)), Style.EMPTY.bold())),
                            topics.onNew(),
                            inner)));
            window(lines, cursor, visible).forEach(row -> rows.add(lineElement(row)));
        }
        if (topics.invalid()) {
            rows.add(lineElement(
                    line(fit(" A topic is lowercase letters, digits and hyphens, at most 50", inner), theme.label())));
        }
        if (topics.running().isPresent()) {
            rows.add(lineElement(pending(topics.proposed()
                    .map(change -> (change.add() ? "Adding " : "Removing ") + change.topic())
                    .orElse("Changing the topics"))));
        }
        topics.note().ifPresent(note -> wrap(noteLine(note), inner).forEach(row -> rows.add(lineElement(padded(row)))));
        String count = topics.topics()
                .map(list -> " · " + list.size() + "/" + RepoInfoClient.TOPIC_LIMIT)
                .orElse("");
        return popup(" Topics of " + repo.fullName() + count + " ", rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /** The confirmation of a topic change, naming the topic and the repository. */
    static String topicQuestion(RepoRef repo, RepoPopup.Topics.Change change) {
        return change.add()
                ? "Add the topic " + change.topic() + " to " + repo.fullName() + "?"
                : "Remove the topic " + change.topic() + " from " + repo.fullName() + "?";
    }

    private static List<KeyMap.Hint> settingsHints(RepoPopup.Settings settings) {
        if (settings.proposed()) {
            return KeyMap.CONFIRM_HINTS;
        }
        if (settings.running().isPresent()) {
            return List.of(new KeyMap.Hint("q", "quit"));
        }
        if (settings.saved().isEmpty()) {
            return List.of(new KeyMap.Hint("esc", "close"));
        }
        return settings.editing().isPresent()
                ? KeyMap.SETTINGS_DESCRIPTION_HINTS
                : KeyMap.settingsHints(settings.editable());
    }

    /** Columns before the value of a setting: the marker, the mark of a change, and the longest name of a value. */
    private static final int SETTING_VALUE = 17;

    /**
     * The settings of the repository: the description, then a checkbox for each merge setting, with the commit message
     * of a method under it. A setting changed and not sent yet has a {@code *}.
     */
    private Element settingsDialog(RepoPopup.Settings settings, RepoRef repo, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 72);
        List<Line> below = new ArrayList<>();
        settings.failure()
                .ifPresent(message -> wrap(failure(message), inner - 1).forEach(row -> below.add(padded(row))));
        settings.saved()
                .filter(saved -> saved.merge().isEmpty())
                .ifPresent(_ -> below.add(
                        line(fit(" GitHub shows the merge settings to who can push only", inner), theme.label())));
        settings.saved()
                .filter(_ -> !settings.editable())
                .ifPresent(saved -> below.add(line(
                        saved.archived()
                                ? " Read-only: the repository is archived"
                                : " Read-only: only its admins change the settings",
                        theme.label())));
        if (settings.saved().isEmpty() && settings.failure().isEmpty()) {
            below.add(padded(pending("Asking GitHub for the settings")));
        }
        if (settings.running().isPresent()) {
            below.add(padded(pending("Changing the settings")));
        }
        if (settings.discarding()) {
            below.add(warningLine("Esc again drops your changes; enter reviews them"));
        }
        settings.note().ifPresent(note -> wrap(noteLine(note), inner - 1).forEach(row -> below.add(padded(row))));
        below.add(Line.empty());
        below.add(settingsKeys(settings, inner));

        List<Line> lines = new ArrayList<>();
        List<RepoPopup.Settings.Row> rows = settings.rows();
        RepoSettings.Changes changes = settings.changes();
        for (int index = 0; index < rows.size(); index++) {
            boolean selected = index == settings.clampedCursor();
            lines.add(settingRow(settings, rows.get(index), changes, selected, inner));
        }
        int visible = Math.max(1, height - 4 - below.size());
        List<Element> elements = new ArrayList<>();
        window(lines, settings.clampedCursor(), visible).forEach(row -> elements.add(lineElement(row)));
        below.forEach(row -> elements.add(lineElement(row)));
        return listDialog(" Settings of " + repo.fullName() + " ", elements, inner, width, height);
    }

    private Line settingRow(
            RepoPopup.Settings settings,
            RepoPopup.Settings.Row row,
            RepoSettings.Changes changes,
            boolean selected,
            int inner) {
        RepoSettings draft = settings.draft().orElseThrow();
        boolean changed = switch (row) {
            case RepoPopup.Settings.Row.Description _ -> changes.description().isPresent();
            case RepoPopup.Settings.Row.Toggle toggle -> changes.flags().containsKey(toggle.flag());
            case RepoPopup.Settings.Row.Message message ->
                changes.messages().stream().anyMatch(text -> text.method() == message.method());
        };
        int room = inner - SETTING_VALUE;
        List<Span> spans = new ArrayList<>();
        spans.add(marker(selected));
        spans.add(Span.styled(
                changed ? "* " : "  ", Style.EMPTY.fg(theme.warning()).bold()));
        switch (row) {
            case RepoPopup.Settings.Row.Description _ -> {
                spans.add(Span.raw(pad("Description", SETTING_VALUE - 4)));
                if (settings.editing().isPresent()) {
                    spans.addAll(cursorLine("", settings.editing().get(), room).spans());
                    // Its own cursor shows where the keys go: the highlight of the row would hide it
                    return Line.from(spans);
                }
                spans.add(
                        draft.description().isEmpty()
                                ? Span.styled("none", theme.label())
                                : Span.raw(fit(draft.description(), room)));
            }
            case RepoPopup.Settings.Row.Toggle toggle -> {
                boolean on = draft.merge().orElseThrow().on().contains(toggle.flag());
                spans.add(checkbox(on));
                spans.add(Span.raw(toggle.flag().label()));
            }
            case RepoPopup.Settings.Row.Message message -> {
                RepoSettings.Merge merge = draft.merge().orElseThrow();
                spans.add(Span.styled(pad("    Message", SETTING_VALUE - 4), theme.label()));
                spans.add(
                        merge.allows(message.method())
                                ? Span.raw(Optional.ofNullable(merge.messages().get(message.method()))
                                        .map(CommitText::label)
                                        .orElse("unknown"))
                                : Span.styled("not allowed", theme.label()));
            }
        }
        return selectable(spans, selected, inner);
    }

    /** The keys of the settings, the same as in the status bar, the first ones when the popup is narrow. */
    private Line settingsKeys(RepoPopup.Settings settings, int inner) {
        List<KeyMap.Hint> hints = new ArrayList<>(settingsHints(settings));
        // The arrows, then e, which space on the description does too, leave a narrow popup first
        for (String spare : List.of("↑↓", "e")) {
            int taken = hints.stream()
                    .mapToInt(hint -> CharWidth.of(hint.key()) + CharWidth.of(hint.label()) + 6)
                    .sum();
            if (taken > inner) {
                hints.removeIf(hint -> hint.key().equals(spare));
            }
        }
        List<Span> spans = new ArrayList<>();
        for (KeyMap.Hint hint : hints) {
            spans.add(Span.styled(" " + hint.key() + " ", theme.keyChip()));
            spans.add(Span.styled(" " + hint.label() + "   ", theme.keyLabel()));
        }
        return padded(Line.from(spans));
    }

    /** What the confirmation says of each change, a line each. */
    private List<Line> settingsChanges(RepoSettings.Changes changes) {
        List<Line> lines = new ArrayList<>();
        // The user has just typed it: its start is enough, so the keys stay in view in a short terminal
        changes.description()
                .ifPresent(text -> lines.add(line(
                        text.isEmpty()
                                ? "Remove the description"
                                : "Description: \u201c" + fit(text, 60).stripTrailing() + "\u201d",
                        theme.label())));
        for (RepoSettings.Flag flag : RepoSettings.Flag.values()) {
            if (changes.flags().containsKey(flag)) {
                lines.add(line(flag.label() + ": " + (changes.flags().get(flag) ? "on" : "off"), theme.label()));
            }
        }
        for (CommitText text : changes.messages()) {
            lines.add(line(
                    (text.method() == MergeMethod.SQUASH ? "Squash" : "Merge") + " commit message: " + text.label(),
                    theme.label()));
        }
        return lines;
    }

    /** Where a tag of the clone stands on the remote, with a symbol so it reads without colour. */
    private Span tagRemote(Tag.Remote remote, String name) {
        return switch (remote) {
            case PUSHED -> Span.styled(" ✓ pushed", Style.EMPTY.fg(theme.success()));
            case MISSING -> Span.styled(" ! not pushed", Style.EMPTY.fg(theme.warning()));
            case MOVED -> Span.styled(" ✗ moved on " + name, Style.EMPTY.fg(theme.error()));
            case UNKNOWN -> Span.styled(" ? unknown", theme.label());
        };
    }

    /** The new tag form: its name and commit, then a message whose subject makes the tag annotated. */
    private Element newTagDialog(RepoPopup.NewTag tag, AppState.OpenRepo open, int width, int height) {
        int room = bodyTextWidth(width);
        RepoPopup.Message message = tag.message();
        boolean onTitle = tag.focus() == RepoPopup.Field.TITLE;
        EditorRows body = editorRows(message.body(), room, !onTitle);
        int bodyRows = Math.max(1, height - 2 - 7);
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(Line.from(
                Span.styled(" On ", theme.label()),
                Span.styled(fit(tagTarget(tag, open), room - 4), Style.EMPTY.fg(theme.reference())))));
        elements.add(lineElement(line(
                " Message · empty for a lightweight tag",
                onTitle ? Style.EMPTY.fg(theme.accent()).bold() : theme.label())));
        elements.add(lineElement(titleLine(message.title(), room, onTitle)));
        elements.add(lineElement(line(
                " Details",
                onTitle ? theme.label() : Style.EMPTY.fg(theme.accent()).bold())));
        elements.add(lines(window(body.rows(), body.cursorRow(), bodyRows)));
        elements.add(lineElement(formFooter(
                tag.running().isPresent(),
                tag.checking() ? "Asking GitHub whether " + tag.name() + " is free" : "Creating the tag",
                message.discarding(),
                tag.note(),
                " ctrl+s done, then enter to create · tab message or details · esc back")));
        return popup(" New tag " + tag.name() + " ", elements)
                .width(readerWidth(width))
                .length(Math.min(height - 2, bodyRows + 7));
    }

    /** A comment on a commit being written: where it goes, then the text as typed. */
    private Element commitComposeDialog(RepoPopup.CommitCompose compose, int width, int height) {
        TextEdit edit = compose.edit();
        String header = " On " + compose.commit().shortSha() + " · " + compose.where() + " · line " + (edit.row() + 1)
                + " of " + edit.lines().size() + " · Markdown";
        Line footer = compose.fromRange()
                        && compose.note().isEmpty()
                        && !compose.discarding()
                        && compose.running().isEmpty()
                ? warningLine("A commit comment takes one line: this goes on the range's last")
                : formFooter(
                        compose.running().isPresent(),
                        "Posting the comment",
                        compose.discarding(),
                        compose.note(),
                        compose.editing().isPresent()
                                ? " ctrl+s done, then enter to save · enter new line · esc back"
                                : " ctrl+s done, then enter to post · enter new line · esc back");
        return textDialog(
                compose.editing().isPresent() ? " Edit your comment " : " Comment on the commit ",
                header,
                edit,
                footer,
                width,
                height);
    }

    private Element reviewComposeDialog(
            PullPopup.ReviewCompose compose, PullScreen pull, Optional<Completion.Offer> offer, int width, int height) {
        TextEdit edit = compose.edit();
        String where = compose.replying()
                .map(thread -> "Reply on " + threadPlace(thread))
                .or(() -> compose.lines().map(lines -> "On " + lines.words() + reviewedCommit(compose, pull)))
                .orElse("Your review comment");
        String goes = compose.amending().isPresent()
                ? " · in your review"
                : compose.reviewable()
                        ? compose.toReview()
                                ? " · goes to your review (tab: post now)"
                                : " · posted now (tab: to your review)"
                        : "";
        String header = " " + where + goes + " · line " + (edit.row() + 1) + " of "
                + edit.lines().size() + " · Markdown";
        String keys = compose.editing().isPresent()
                ? " ctrl+s done, then enter to save · ctrl+r replies · esc back"
                : compose.toReview()
                        ? " ctrl+s keeps it for your review · ctrl+r replies · esc back"
                        : " ctrl+s done, then enter to post · ctrl+r replies · esc back";
        Line footer = formFooter(
                compose.running().isPresent(), "Posting the comment", compose.discarding(), compose.note(), keys);
        String title = compose.editing().isPresent() || compose.amending().isPresent()
                ? " Edit your review comment "
                : compose.replying().isPresent() ? " Reply " : " Review comment ";
        return textDialog(
                title,
                header,
                edit,
                choiceLines(offer, compose.completion(), width),
                replyKeys(compose.completion()).orElse(footer),
                width,
                height);
    }

    /** The review popup: the event Tab picks, the comments it sends, then the summary being written. */
    private Element reviewDialog(
            PullPopup.Review review, PullScreen pull, Optional<Completion.Offer> offer, int width, int height) {
        TextEdit edit = review.edit();
        int count = pull.pending().size();
        String header = " "
                + switch (review.event()) {
                    case COMMENT -> "[comment] approve  request changes";
                    case APPROVE -> " comment [approve] request changes";
                    case REQUEST_CHANGES -> " comment  approve [request changes]";
                }
                + " · " + (count == 0 ? "no line comments" : plural(String.valueOf(count), "line comment"))
                + " · Markdown";
        Line footer = formFooter(
                review.running().isPresent(),
                "Sending the review",
                review.discarding(),
                review.note(),
                " tab event · ctrl+s done, then enter to send · ctrl+r replies · esc back");
        return textDialog(
                " Review #" + pull.number() + " ",
                header,
                edit,
                choiceLines(offer, review.completion(), width),
                replyKeys(review.completion()).orElse(footer),
                width,
                height);
    }

    /** Where a review thread is, in words: its file's name and its line. */
    private static String threadPlace(ReviewThread thread) {
        String name = thread.path().substring(thread.path().lastIndexOf('/') + 1);
        int line = thread.line() > 0 ? thread.line() : thread.originalLine();
        return name + (line > 0 ? (thread.left() ? " old line " : " line ") + line : "");
    }

    /** The commit a review comment goes on, in words, when it is not the head of the pull request. */
    private static String reviewedCommit(PullPopup.ReviewCompose compose, PullScreen pull) {
        boolean head = pull.head()
                .map(PullRequest::headSha)
                .filter(compose.commitId()::equals)
                .isPresent();
        return head ? "" : " of the commit " + Commit.shortSha(compose.commitId());
    }

    /**
     * The commit a new tag goes on, in words: the one chosen in the history, the checked-out one, or on GitHub the head
     * of the default branch, named once GitHub said which commit it is.
     */
    private static String tagTarget(RepoPopup.NewTag tag, AppState.OpenRepo open) {
        if (tag.target().isPresent()) {
            return tag.target().get().shortSha() + " " + tag.target().get().headline();
        }
        if (tag.onGitHub()) {
            String branch = RepoPlan.defaultBranch(open).orElse("the default branch");
            return tag.commit()
                    .map(commit -> commit.shortSha() + " " + commit.headline() + ", the head of " + branch)
                    .orElse("the head of " + branch);
        }
        return open.git()
                .filter(git -> !git.detached())
                .map(git -> "the checked-out commit of " + git.branch())
                .orElse("the checked-out commit");
    }

    /** The new tag's question: its name, its repository on GitHub, its commit, and whether it carries a message. */
    private static String newTagQuestion(RepoPopup.NewTag tag, AppState.OpenRepo open) {
        String kind = tag.annotation()
                .map(text ->
                        "an annotated tag: \u201c" + text.lines().findFirst().orElse("") + "\u201d")
                .orElse("a lightweight tag, with no message");
        if (tag.onGitHub()) {
            return "Create the tag " + tag.name() + " in " + open.repo().fullName() + " on GitHub, on "
                    + tagTarget(tag, open) + "? It is " + kind
                    + ". Anyone who can read the repository sees it, and a workflow triggered by tags may start.";
        }
        return "Create the tag " + tag.name() + " on " + tagTarget(tag, open) + "? It is " + kind
                + ". Nothing is pushed.";
    }

    /** How far a branch is from the default branch, in words: "3 ahead · 1 behind", "even", or "default". */
    private static String branchGap(Branch branch, String defaultBranch) {
        if (branch.name().equals(defaultBranch)) {
            return "default";
        }
        return branch.gap()
                .map(gap -> {
                    List<String> parts = new ArrayList<>();
                    if (gap.ahead() > 0) {
                        parts.add(gap.ahead() + " ahead");
                    }
                    if (gap.behind() > 0) {
                        parts.add(gap.behind() + " behind");
                    }
                    return parts.isEmpty() ? "even with " + defaultBranch : String.join(" · ", parts);
                })
                .orElse("no shared history");
    }

    /** One file of the clone, read-only: line numbers, then the text in syntax colours, shifted by ← and →. */
    private Element fileDialog(
            RepoPopup.File file, CommentText.Links links, RepoWork work, int width, int height, Instant now) {
        return fileDialog(file, links, work, width, height, now, null, false);
    }

    private Element fileDialog(
            RepoPopup.File file,
            CommentText.Links links,
            RepoWork work,
            int width,
            int height,
            Instant now,
            CodeJump.File jump,
            boolean fromSearch) {
        TextSearch search = jump == null ? work.textSearch() : jump.search();
        Optional<PullPopup.Diff> commitDiff = file.blaming().flatMap(RepoPopup.Blaming::diff);
        if (commitDiff.isPresent()) {
            PullPopup.Diff diff = commitDiff.get();
            String title = diff.commit()
                    .map(commit -> " " + fit(commit.headline(), Math.max(8, readerWidth(width) - 8)) + " ")
                    .orElse(" Diff ");
            String subject = " " + file.path()
                    + diff.commit().map(commit -> " · " + commit.shortSha()).orElse("");
            return diffDialog(
                    search,
                    diff,
                    subject,
                    title,
                    List.of("↑↓ line", "space range", "o browser", "y copy sha", "←→ file", "esc back"),
                    file.commit().isPresent(),
                    file.commit().isPresent()
                            ? "Asking GitHub for the changed files"
                            : "Asking git for the changed files",
                    width,
                    height);
        }
        Optional<String> language = CodeView.language(file.path());
        List<Element> elements = new ArrayList<>();
        int visible = readerRows(height);
        String position = "";
        Optional<Line> searching = Optional.empty();
        if (file.failure().isPresent()) {
            elements.add(lineElement(line(" " + file.path(), theme.label())));
            elements.add(lines(List.of(failure(file.failure().get()))));
        } else if (file.text().isEmpty()) {
            elements.add(lineElement(line(" " + file.path(), theme.label())));
            elements.add(lines(List.of(pending("Reading the file"))));
        } else if (file.laidOut()) {
            List<CommentText.Row> rows = CommentText.layout(file.text().get(), readerTextWidth(width), links);
            Optional<CommentText.Link> chosen = new LinkedText(LinkedText.filePlace(file), rows)
                    .chosen(jump == null ? work.link() : ChosenLink.NONE);
            String place = LinkedText.filePlace(file);
            Map<Integer, List<TextSearch.Piece>> found = TextSearch.marked(rows, search.marks(place, ""));
            searching = searchLine(search, place, rows, readerTextWidth(width));
            String where = file.commit().isPresent() ? " · on GitHub" : "";
            elements.add(lineElement(line(" " + file.path() + where + " · read-only", theme.label())));
            int start = Clamp.to(file.scroll(), rows.size() - visible);
            int end = Math.min(rows.size(), start + visible);
            List<Line> shown = new ArrayList<>();
            for (int index = start; index < end; index++) {
                shown.add(indented(found(markedSpans(rows.get(index), chosen, index), found.get(index))));
            }
            elements.add(lines(shown));
            position = rows.size() > visible ? "  rows %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
        } else {
            List<Line> code = CodeView.lines(file.text().get(), language, theme);
            Optional<RepoPopup.Blaming> blaming = file.blaming();
            elements.add(lineElement(
                    blaming.isPresent()
                            ? blameHeading(file.path(), blaming.get())
                            : line(
                                    " " + file.path() + " · " + plural(String.valueOf(code.size()), "line")
                                            + language.map(id -> " · " + id).orElse("") + " · read-only",
                                    theme.label())));
            int gutter = String.valueOf(code.size()).length() + 1;
            int room = codeRoom(width, code.size(), blaming.isPresent());
            String place = TextSearch.filePlace(file);
            var plain = search.place().equals(place)
                    ? TextSearch.fileRows(file.text().get())
                    : List.<CommentText.Row>of();
            var matches = TextSearch.marked(plain, search.marks(place, ""));
            searching = searchLine(search, place, plain, readerTextWidth(width));
            int start = startWith(
                    blaming.map(RepoPopup.Blaming::cursor).orElse(file.scroll()), file.scroll(), code.size(), visible);
            int end = Math.min(code.size(), start + visible);
            List<Line> shown = new ArrayList<>();
            for (int index = start; index < end; index++) {
                List<Span> spans = new ArrayList<>();
                if (blaming.isPresent()) {
                    spans.addAll(blameSpans(blaming.get(), index, index == start, now));
                }
                spans.add(Span.styled(padLeft(String.valueOf(index + 1), gutter) + " ", theme.label()));
                spans.addAll(CodeView.slice(
                                Line.from(found(code.get(index).spans(), matches.get(index))), file.column(), room)
                        .spans());
                boolean chosen = blaming.isPresent()
                        ? blaming.get().cursor() == index
                        : file.line().isPresent()
                                && file.line().getAsInt() <= index
                                && index <= (jump == null ? file.line().getAsInt() : jump.end());
                shown.add(chosen ? selectable(spans, true, readerTextWidth(width)) : Line.from(spans));
            }
            elements.add(lines(shown));
            position = code.size() > visible ? "  lines %d–%d of %d".formatted(start + 1, end, code.size()) : "";
            if (file.column() > 0) {
                position += "  from column " + (file.column() + 1);
            }
        }
        String keys = file.blaming().isPresent()
                ? " ↑↓ line · enter commit · o commit on github · esc back"
                : (file.laidOut() ? " ↑↓ scroll" : " ↑↓ scroll · ←→ shift")
                        + (file.commit().isPresent() ? " · o github" : " · e edit") + " · b blame · esc "
                        + (file.back().isPresent() ? "back" : "close");
        if (jump != null) {
            keys = " " + (jump.notice().isEmpty() ? "↑↓ scroll" : jump.notice()) + (fromSearch ? " · g repository" : "")
                    + " · o github · esc back";
        }
        String shownKeys =
                file.text().isPresent() ? withFind(keys + position, readerTextWidth(width)) : keys + position;
        elements.add(lineElement(searching.orElseGet(() -> line(shownKeys, theme.label()))));
        return popup(" " + file.path().substring(file.path().lastIndexOf('/') + 1) + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** Columns of the blame beside each line: the short sha, the author and the age, with a space between. */
    static int codeRoom(int width, int lines, boolean blame) {
        return Math.max(
                1, readerTextWidth(width) - String.valueOf(lines).length() - 2 - (blame ? BLAME_COLUMNS + 2 : 0));
    }

    private static final int BLAME_COLUMNS = 7 + 1 + 12 + 1 + 4;

    /** The commit of the line under the cursor, or why the blame is not there yet. */
    private Line blameHeading(String path, RepoPopup.Blaming blaming) {
        if (blaming.failure().isPresent()) {
            return failure(blaming.failure().get());
        }
        if (blaming.blame().isEmpty()) {
            return pending("Asking who last changed each line of " + path);
        }
        Optional<Blame.Range> chosen = blaming.chosen();
        if (chosen.isEmpty() || !chosen.get().committed()) {
            return line(" " + path + " · blame · not committed yet", theme.label());
        }
        Commit commit = chosen.get().commit();
        return Line.from(
                Span.styled(" " + path + " · blame · ", theme.label()),
                Span.styled(commit.shortSha(), referenceStyle()),
                Span.raw(" " + commit.headline()));
    }

    /**
     * The blame beside line {@code index}: the commit, author and age on the first line of a run of lines from one
     * commit, and on the first line in view, so every screen names its commits; blank on the others.
     */
    private List<Span> blameSpans(RepoPopup.Blaming blaming, int index, boolean top, Instant now) {
        Optional<Blame.Range> range = blaming.blame().flatMap(blame -> blame.at(index + 1));
        if (range.isEmpty() || (range.get().start() != index + 1 && !top)) {
            return List.of(Span.styled(" ".repeat(BLAME_COLUMNS + 2), theme.label()));
        }
        if (!range.get().committed()) {
            return List.of(
                    Span.styled(" " + fit("not committed", BLAME_COLUMNS) + " ", Style.EMPTY.fg(theme.warning())));
        }
        Commit commit = range.get().commit();
        return List.of(
                Span.styled(" " + commit.shortSha() + " ", referenceStyle()),
                Span.styled(fit(commit.author(), 12) + " ", Style.EMPTY),
                Span.styled(padLeft(age(commit.authoredAt(), now), 4) + " ", theme.label()));
    }

    /** The heading of a picker: "Labels", "Assignees" or "Reviewers". */
    private static String pickerHeading(Picking picking) {
        return switch (picking) {
            case LABELS -> "Labels";
            case ASSIGNEES -> "Assignees";
            case REVIEWERS -> "Reviewers";
        };
    }

    /** What a picker says while GitHub is asked. */
    private static String pickerAsking(Picking picking) {
        return switch (picking) {
            case LABELS -> "Asking GitHub for the labels";
            case ASSIGNEES -> "Asking GitHub who can be assigned";
            case REVIEWERS -> "Asking GitHub who can review";
        };
    }

    /** What a picker says when there is nothing to choose from. */
    private static String pickerEmpty(Picking picking) {
        return switch (picking) {
            case LABELS -> " This repository has no labels.";
            case ASSIGNEES -> " Nobody can be assigned in this repository.";
            case REVIEWERS -> " Nobody else can review in this repository.";
        };
    }

    /** A label keeps GitHub's colour, a team is a reference; a login is plain. */
    private Style pickedStyle(Picking picking, Map<String, Integer> colors, String name) {
        return switch (picking) {
            case LABELS -> theme.labelColor(Optional.ofNullable(colors.get(name)));
            case ASSIGNEES -> Style.EMPTY;
            case REVIEWERS -> Reviewers.isTeam(name) ? referenceStyle() : Style.EMPTY;
        };
    }

    /**
     * The label or assignee picker: every name, the ticked ones marked, the cursor's row kept in view. In the label
     * picker, a filter line while one is typed, and a name no label has offered as a new label.
     */
    private Element labelDialog(PullPopup.Labels labels, int number, int width, int height, boolean discussion) {
        List<Element> rows = new ArrayList<>();
        int inner = Math.min(readerTextWidth(width), 60);
        rows.add(lineElement(line(
                " " + pickerHeading(labels.picking()) + " of #" + number + " · "
                        + labels.chosen().size() + " ticked",
                theme.label())));
        boolean filtered = labels.typing() || !labels.filter().isEmpty();
        if (filtered) {
            rows.add(lineElement(Line.from(
                    Span.styled(" " + labels.picking().singular() + "  ", theme.label()),
                    Span.styled(
                            typedText(labels.filter(), labels.typing(), inner - 14),
                            Style.EMPTY.fg(theme.accent()).bold()))));
        }
        int visible = Math.max(
                1, readerRows(height) - (filtered ? 1 : 0) - (labels.note().isPresent() ? 1 : 0));
        if (labels.failure().isPresent()) {
            rows.add(lineElement(failure(labels.failure().get())));
        } else if (labels.available().isEmpty()) {
            rows.add(lineElement(pending(pickerAsking(labels.picking()))));
        } else if (labels.available().get().isEmpty() && labels.rows() == 0) {
            rows.add(lineElement(line(pickerEmpty(labels.picking()), theme.label())));
        } else if (labels.rows() == 0) {
            rows.add(lineElement(line(" No " + labels.picking().singular() + " matches.", theme.label())));
        } else {
            List<Line> lines = new ArrayList<>();
            List<String> names = labels.shown();
            int cursor = labels.clampedCursor();
            for (int index = 0; index < names.size(); index++) {
                String name = names.get(index);
                boolean ticked = labels.chosen().contains(name);
                boolean changed = ticked != labels.current().contains(name);
                lines.add(selectable(
                        List.of(
                                marker(index == cursor),
                                checkbox(ticked),
                                Span.styled(
                                        fit(name, Math.max(4, inner - 12)),
                                        pickedStyle(labels.picking(), labels.colors(), name)),
                                Span.styled(changed ? (ticked ? " +" : " -") : "", Style.EMPTY.fg(theme.warning()))),
                        index == cursor,
                        inner));
            }
            labels.newName()
                    .ifPresent(name -> lines.add(selectable(
                            List.of(
                                    marker(labels.onNew()),
                                    Span.styled(
                                            switch (labels.picking()) {
                                                case LABELS -> "+ create label ";
                                                case ASSIGNEES -> "+ assign ";
                                                case REVIEWERS -> "+ ask ";
                                            },
                                            Style.EMPTY.fg(theme.success())),
                                    Span.styled(fit(name, Math.max(4, inner - 17)), Style.EMPTY.bold())),
                            labels.onNew(),
                            inner)));
            window(lines, cursor, visible).forEach(row -> rows.add(lineElement(row)));
        }
        if (labels.lookup().checking()) rows.add(lineElement(pending("Checking login")));
        if (labels.running().isPresent()) {
            rows.add(lineElement(pending(labels.proposed()
                    .map(change -> (change.create() ? "Creating the label " : "Deleting the label ") + change.name())
                    .orElse("Changing the labels"))));
        }
        labels.note().ifPresent(note -> wrap(noteLine(note), inner).forEach(row -> rows.add(lineElement(padded(row)))));
        rows.add(lineElement(line(
                discussion
                        ? " space tick · enter done · esc cancel"
                        : labels.editsRepository()
                                ? " space tick · / find or new · enter done · esc cancel"
                                : labels.findable() ? loginKeys(labels) : " space tick · enter done · esc cancel",
                theme.label())));
        return popup(" Edit " + labels.picking().plural() + " ", rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    private static String loginKeys(PullPopup.Labels labels) {
        return " "
                + String.join(
                        " · ",
                        KeyMap.loginHints(labels).stream()
                                .filter(hint -> labels.typing() || !hint.key().equals("↑↓"))
                                .map(hint -> hint.key() + " " + hint.label())
                                .toList());
    }

    /** The confirmation of a label creation or deletion, naming the label and the repository. */
    static String labelQuestion(RepoRef repo, PullPopup.Labels.RepoLabel change) {
        return change.create()
                ? "Create the label " + change.name() + " in " + repo.fullName() + "?"
                : "Delete the label " + change.name() + " from " + repo.fullName()
                        + "? GitHub takes it off every issue and pull request, and cannot bring it back.";
    }

    /** How many items lose the label a deletion would remove, once GitHub has counted them. */
    static String labelUsesLine(PullPopup.Labels.RepoLabel change) {
        if (change.counting().isPresent()) {
            return "Counting the issues and pull requests that carry it…";
        }
        return change.uses()
                .map(uses -> uses.total() == 0
                        ? "No issue or pull request carries it."
                        : (uses.total() == 1 ? "1 item loses" : uses.total() + " issues and pull requests lose")
                                + " it: " + uses.open() + " open, " + uses.closed() + " closed.")
                .orElse("GitHub could not count the items that carry it.");
    }

    /**
     * The label or assignee picker for the marked items: every name, the ticked ones marked, and beside a name some of
     * the items have, how many have it. + is a name some item gains, - one that comes off those that have it.
     */
    private Element bulkLabelDialog(BulkLabels labels, int width, int height) {
        List<Element> rows = new ArrayList<>();
        int inner = Math.min(readerTextWidth(width), 60);
        int total = labels.items().size();
        String named = total == 1
                ? "#" + labels.items().getFirst().number()
                : plural(String.valueOf(total), Dashboard.Bulk.noun(labels.items()));
        rows.add(lineElement(line(
                " " + pickerHeading(labels.picking()) + " of " + named + inRepos(labels.items()) + " · "
                        + labels.chosen().size() + " ticked",
                theme.label())));
        boolean severalRepos = labels.repos().size() > 1;
        int visible = readerRows(height) - (severalRepos ? 1 : 0);
        if (labels.failure().isPresent()) {
            rows.add(lineElement(failure(labels.failure().get())));
        } else if (labels.available().isEmpty()) {
            rows.add(lineElement(pending(pickerAsking(labels.picking()))));
        } else if (labels.available().get().isEmpty()) {
            rows.add(lineElement(line(
                    severalRepos ? " These repositories have no label in common." : pickerEmpty(labels.picking()),
                    theme.label())));
        } else {
            if (severalRepos) {
                rows.add(lineElement(line(" Only the labels they all have", theme.label())));
            }
            List<Line> lines = new ArrayList<>();
            List<String> names = labels.available().get();
            int cursor = Math.min(labels.cursor(), names.size() - 1);
            for (int index = 0; index < names.size(); index++) {
                String name = names.get(index);
                boolean ticked = labels.chosen().contains(name);
                int count = labels.count(name);
                String change = labels.dropped().contains(name) ? " -" : ticked && count < total ? " +" : "";
                String some = total > 1 && count > 0 && count < total ? " " + count + "/" + total : "";
                lines.add(selectable(
                        List.of(
                                marker(index == cursor),
                                checkbox(ticked),
                                Span.styled(
                                        fit(name, Math.max(4, inner - 16)),
                                        pickedStyle(labels.picking(), labels.colors(), name)),
                                Span.styled(some, theme.label()),
                                Span.styled(change, Style.EMPTY.fg(theme.warning()))),
                        index == cursor,
                        inner));
            }
            window(lines, cursor, visible).forEach(row -> rows.add(lineElement(row)));
        }
        rows.add(lineElement(line(" space tick · enter done · esc cancel", theme.label())));
        return popup(" Edit " + labels.picking().plural() + " ", rows)
                .width(Math.min(readerWidth(width), inner + 4))
                .length(Math.min(height - 2, rows.size() + 2));
    }

    /**
     * The changed files, of the pull request or of one commit: an index, then each patch, scrolled by the arrows; ← and
     * → jump between files. {@code agent} is whether : asks a coding agent about the pull request from here, and {@code
     * thread} whether a asks about the review thread under the cursor.
     */
    private Element diffDialog(
            TextSearch search,
            PullPopup.Diff diff,
            PullScreen pull,
            boolean agent,
            boolean thread,
            int width,
            int height) {
        String subject = diff.commit()
                .map(commit -> " #" + pull.number() + " · " + commit.shortSha() + signedWord(commit))
                .orElse(" #" + pull.number());
        List<String> keys = diff.commit().isPresent()
                ? List.of("↑↓ line", "space range", "o browser", "y copy sha", "←→ file", "esc back")
                : agent
                        ? List.of(
                                "↑↓ line",
                                "space range",
                                ": ask agent",
                                "tab commits",
                                "o browser",
                                "←→ file",
                                "esc close")
                        : List.of("↑↓ line", "space range", "tab commits", "o browser", "←→ file", "esc close");
        String title = diff.commit()
                .map(commit -> " " + fit(commit.headline(), Math.max(8, readerWidth(width) - 8)) + " ")
                .orElse(" Diff ");
        return diffDialog(
                search, diff, subject, title, keys, true, thread, "Asking GitHub for the changed files", width, height);
    }

    /** The changes of the clone against its last commit, in the pull request's diff popup. */
    private Element localDiffDialog(TextSearch search, RepoPopup.Changes changes, int width, int height) {
        return diffDialog(
                search,
                changes.diff(),
                " Against the last commit",
                " Local changes ",
                List.of("↑↓ line", "enter open file", "space range", "←→ file", "esc close"),
                false,
                "Asking git for the changes",
                width,
                height);
    }

    Element diffDialog(
            TextSearch search,
            PullPopup.Diff diff,
            String subject,
            String title,
            List<String> keys,
            boolean onGitHub,
            String asking,
            int width,
            int height) {
        return diffDialog(search, diff, subject, title, keys, onGitHub, false, asking, width, height);
    }

    /**
     * @param onGitHub whether the files are a pull request's, which GitHub lists a page at a time and shows when they
     *     have no patch here
     * @param thread whether a asks a coding agent about the review thread under the cursor
     */
    private Element diffDialog(
            TextSearch search,
            PullPopup.Diff diff,
            String subject,
            String title,
            List<String> keys,
            boolean onGitHub,
            boolean thread,
            String asking,
            int width,
            int height) {
        List<Element> elements = new ArrayList<>();
        int visible = diffRows(height, diff);
        Optional<Line> searching = Optional.empty();
        String position = "";
        if (diff.files().isPresent()) {
            List<FileDiff> files = diff.files().get();
            int additions = files.stream().mapToInt(FileDiff::additions).sum();
            int deletions = files.stream().mapToInt(FileDiff::deletions).sum();
            // GitHub gives a commit's files more at once than a pull request's
            boolean cut = onGitHub
                    && files.size()
                            == (diff.commit().isEmpty() ? PullClient.PAGE_LIMIT : CommitClient.COMMIT_FILE_LIMIT);
            String more = cut ? " (first page)" : "";
            DiffText.Layout layout = DiffText.layout(diff, readerTextWidth(width), onGitHub);
            String heading = subject + " · " + plural(String.valueOf(files.size()), "file") + more + " · +" + additions
                    + " -" + deletions
                    + diff.comments()
                            .flatMap(PullPopup.CommitComments::comments)
                            .filter(list -> !list.isEmpty())
                            .map(list -> " · " + plural(String.valueOf(list.size()), "comment"))
                            .orElse("")
                    + threadCount(diff)
                    + viewedCount(diff, files)
                    + diff.threads()
                            .map(PullPopup.ReviewThreads::pending)
                            .filter(list -> !list.isEmpty())
                            .map(list -> " · " + list.size() + " in your review")
                            .orElse("");
            elements.add(lineElement(Line.from(
                    Span.styled(heading, theme.label()),
                    diffPlace(layout, diff, readerTextWidth(width) - CharWidth.of(heading)))));
            List<DiffText.Row> rows = layout.rows();
            if (!TextSearch.searchable(diff)) search = TextSearch.NONE;
            String place = TextSearch.diffPlace(diff);
            var plain = search.place().equals(place) ? TextSearch.patchRows(rows) : List.<CommentText.Row>of();
            var matches = TextSearch.marked(plain, search.marks(place, ""));
            searching = searchLine(search, place, plain, readerTextWidth(width));
            int start = startWith(diff.cursor(), diff.scroll(), rows.size(), visible);
            int end = Math.min(rows.size(), start + visible);
            int from = Math.min(diff.cursor(), diff.mark().orElse(diff.cursor()));
            int to = Math.max(diff.cursor(), diff.mark().orElse(diff.cursor()));
            List<Line> text = new ArrayList<>();
            for (int index = start; index < end; index++) {
                DiffText.Row row = rows.get(index);
                text.add(selectable(
                        found(diffSpans(row), matches.get(index)),
                        index >= from && index <= to,
                        readerTextWidth(width) + 1));
            }
            elements.add(lines(text));
            position = rows.size() > visible ? "  lines %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
        } else {
            elements.add(lineElement(line(subject, theme.label())));
            elements.add(lines(List.of(diff.failure()
                    .map(message -> failure("Cannot read the files: " + message))
                    .orElseGet(() -> pending(asking)))));
        }
        diff.failure()
                .filter(_ -> diff.files().isPresent())
                .ifPresent(message -> elements.add(lineElement(failure(message))));
        boolean own = diff.files().isPresent()
                && AppModel.onOwnComment(diff, DiffText.layout(diff, readerTextWidth(width), onGitHub));
        KeyMap.DiffSpot spot = diff.files().isPresent() && onGitHub
                ? diffSpot(diff, DiffText.layout(diff, readerTextWidth(width), onGitHub), thread)
                : KeyMap.DiffSpot.NONE;
        String footer = diffKeys(keys, diff, own, spot, readerTextWidth(width) - CharWidth.of(position)) + position;
        elements.add(lineElement(searching.orElseGet(() ->
                line(TextSearch.searchable(diff) ? withFind(footer, readerTextWidth(width)) : footer, theme.label()))));
        return popup(title, elements).width(readerWidth(width)).length(height - 2);
    }

    /**
     * The review threads a diff shows, counted for its heading: {@code · 3 threads, 1 resolved}. The diff of one commit
     * counts the threads started on it.
     */
    private static String threadCount(PullPopup.Diff diff) {
        List<ReviewThread> threads = diff.threads().flatMap(PullPopup.ReviewThreads::threads).orElse(List.of()).stream()
                .filter(thread -> diff.commit()
                        .map(commit ->
                                thread.commit().filter(commit.sha()::equals).isPresent())
                        .orElse(true))
                .toList();
        if (threads.isEmpty()) {
            return "";
        }
        long resolved = threads.stream().filter(ReviewThread::resolved).count();
        return " · " + plural(String.valueOf(threads.size()), "thread")
                + (resolved > 0 ? ", " + resolved + " resolved" : "");
    }

    /** How many files of the whole diff the user marked as viewed, once GitHub said: {@code · 2/5 viewed}. */
    private static String viewedCount(PullPopup.Diff diff, List<FileDiff> files) {
        return diff.viewed()
                .flatMap(PullPopup.Viewed::files)
                .map(read -> " · "
                        + files.stream()
                                .filter(file -> read.of(file.path()) == ViewedFiles.State.VIEWED)
                                .count()
                        + "/" + files.size() + " viewed")
                .orElse("");
    }

    /** The hints of a diff in the status bar, knowing whether the cursor is on the user's own comment. */
    private static List<KeyMap.Hint> diffHints(int width, List<KeyMap.Hint> hints, Optional<PullPopup.Diff> diff) {
        return diffHints(width, hints, diff, false);
    }

    private static List<KeyMap.Hint> diffHints(
            int width, List<KeyMap.Hint> hints, Optional<PullPopup.Diff> diff, boolean asksThread) {
        // without comments or threads, nothing under the cursor changes the hints: the layout is not needed, and laying
        // it out here as a pull request's would evict the local diff's layout the dialog draws
        Optional<PullPopup.Diff> read = diff.filter(shown -> shown.files().isPresent())
                .filter(shown -> shown.comments().isPresent() || shown.threads().isPresent());
        Optional<DiffText.Layout> layout = read.map(shown -> DiffText.layout(shown, readerTextWidth(width), true));
        boolean own = read.filter(shown -> AppModel.onOwnComment(shown, layout.orElseThrow()))
                .isPresent();
        KeyMap.DiffSpot spot = read.map(shown -> diffSpot(shown, layout.orElseThrow(), asksThread))
                .orElse(KeyMap.DiffSpot.NONE);
        return KeyMap.diffHints(hints, diff, own, spot);
    }

    /** What the cursor of a pull request's diff is on, for its keys: a thread, a file, and whether w writes a review. */
    static KeyMap.DiffSpot diffSpot(PullPopup.Diff diff, DiffText.Layout layout, boolean asksThread) {
        if (diff.threads().isEmpty()) {
            return KeyMap.DiffSpot.NONE;
        }
        Optional<Boolean> thread = AppModel.threadAt(diff, layout).map(ReviewThread::resolved);
        Optional<Boolean> viewed = AppModel.viewedFileAt(diff, layout)
                .map(path -> diff.viewed().orElseThrow().of(path) == ViewedFiles.State.VIEWED);
        boolean onComment = thread.isPresent() || AppModel.draftAt(diff, layout).isPresent();
        return new KeyMap.DiffSpot(thread, asksThread && thread.isPresent(), viewed, true, !onComment);
    }

    static String diffKeys(
            List<String> keys, PullPopup.Diff diff, boolean onOwnComment, KeyMap.DiffSpot spot, int room) {
        List<String> parts = new ArrayList<>();
        for (String key : keys) {
            if (key.startsWith("esc") && spot.review()) {
                parts.add("w review");
            }
            if (key.startsWith("esc") && diff.mark().isPresent()) {
                parts.add("esc drop range");
            } else {
                parts.add(key);
            }
            if (key.startsWith("space") && (diff.commentable() || diff.reviewable())) {
                if (onOwnComment) {
                    parts.add("e edit");
                    parts.add("del delete");
                } else if (spot.comments()) {
                    parts.add("c comment");
                }
                spot.hints().forEach(hint -> parts.add(hint.key() + " " + hint.label()));
            }
        }
        while (parts.size() > 2 && CharWidth.of(" " + String.join(" · ", parts)) > room) {
            parts.remove(parts.size() - 2);
        }
        return " " + String.join(" · ", parts);
    }

    /**
     * The agent sessions on the item, each with its state and its agent, then the linked pull requests or issues to choose
     * from: state, number and title. One in another repository names it.
     */
    private Element linksDialog(PullPopup.Links links, DetailScreen detail, AgentState agents, int width, int height) {
        int dialogWidth = Math.min(readerWidth(width), Math.max(confirmWidth(width), 72));
        int inner = dialogWidth - 4;
        RepoRef from = detail instanceof PullScreen pull
                ? pull.head().map(PullRequest::repo).orElse(null)
                : detail instanceof IssueScreen issue
                        ? issue.head().map(Issue::repo).orElse(null)
                        : null;
        List<String> references = links.items().stream()
                .map(item -> from == null ? "#" + item.number() : item.reference(from))
                .toList();
        int referenceWidth = references.stream().mapToInt(CharWidth::of).max().orElse(0);
        // A pull request that only closes issues says so in the title: the word would say the same on every row
        boolean closesOnly = detail instanceof PullScreen
                && links.others().isEmpty()
                && links.sessions().isEmpty()
                && links.branches().isEmpty()
                && links.items().stream().allMatch(item -> item.relation() == Linked.Relation.CLOSES);
        String gap = links.others().isEmpty() ? "" : " ";
        int relationWidth = Math.max(
                RELATION_WIDTH,
                links.items().stream()
                                .mapToInt(item -> relationWord(item.relation()).length())
                                .max()
                                .orElse(0)
                        + 1);
        List<Line> rows = new ArrayList<>();
        for (long id : links.sessions()) {
            boolean selected = rows.size() == links.cursor();
            Optional<CloudRow> task = agents.cloud().row(id);
            Optional<AgentQuestion> run = agents.run(id);
            Optional<AgentRow> row = task.<AgentRow>map(value -> value).or(() -> run);
            List<Span> spans = new ArrayList<>(List.of(
                    marker(selected),
                    row.map(value -> Span.styled(
                                    " " + value.status().symbol() + " ", agentView.agentStyle(value.status())))
                            .orElseGet(() -> Span.styled(" · ", theme.label())),
                    Span.styled(gap + pad("session", relationWidth), theme.label())));
            if (row.isPresent()) {
                String agent = task.map(CloudRow::place)
                        .orElseGet(() -> run.orElseThrow().kind().title());
                spans.add(Span.styled(agent, referenceStyle()));
                spans.add(Span.raw(" " + row.get().stateWord() + " · "
                        + AgentView.agentText(task.map(CloudRow::firstLine).orElseGet(row.get()::title))));
            } else {
                spans.add(Span.styled("removed", theme.label()));
            }
            rows.add(selectable(spans, selected, inner));
        }
        for (int index = 0; index < links.items().size(); index++) {
            Linked item = links.items().get(index);
            boolean selected = links.sessions().size() + index == links.cursor();
            String reference = pad(references.get(index), referenceWidth + 1);
            List<Span> spans =
                    new ArrayList<>(List.of(marker(selected), Span.styled(pickerIcon(item), linkedStyle(item))));
            if (!closesOnly) {
                spans.add(Span.styled(gap + pad(relationWord(item.relation()), relationWidth), theme.label()));
            }
            spans.add(Span.styled(reference, referenceStyle()));
            spans.add(Span.raw(" " + item.title()));
            rows.add(selectable(spans, selected, inner));
        }
        for (LinkedBranch branch : links.branches()) {
            boolean selected = rows.size() == links.cursor();
            rows.add(selectable(
                    List.of(
                            marker(selected),
                            Span.styled(" ⎇ ", theme.label()),
                            Span.styled(gap + pad("branch", relationWidth), theme.label()),
                            Span.styled(from == null ? branch.name() : branch.reference(from), referenceStyle())),
                    selected,
                    inner));
        }
        for (var row : links.others()) {
            boolean selected = rows.size() == links.cursor();
            rows.add(linkRow(row, from, selected, inner, relationWidth));
        }
        int noteRows = links.unread().isPresent() ? 1 : 0;
        int room = Math.max(1, height - 2 - 2 - 2 - noteRows);
        List<Element> elements = new ArrayList<>();
        elements.add(lines(window(rows, links.cursor(), room)));
        links.unread().ifPresent(why -> elements.add(lineElement(line(" " + why, theme.label()))));
        elements.add(lineElement(Line.empty()));
        elements.add(lineElement(padded(Line.from(
                Span.styled(" enter ", theme.keyChip()),
                Span.styled(" open   ", theme.keyLabel()),
                Span.styled(" o ", theme.keyChip()),
                Span.styled(" browser   ", theme.keyLabel()),
                Span.styled(" esc ", theme.keyChip()),
                Span.styled(" close", theme.keyLabel())))));
        String title = closesOnly ? " Issues #" + detail.number() + " closes " : " Linked to #" + detail.number() + " ";
        return popup(title, elements).width(dialogWidth).length(Math.min(rows.size(), room) + noteRows + 2 + 2);
    }

    private static final int RELATION_WIDTH = 11;

    /**
     * The stack of the pull request on screen, from the top to the bottom as GitHub draws it, then its base branch:
     * each row its position, number, title, head branch and state, the review decision and the checks the pull
     * requests tab already read, and {@code ▸} on the pull request on screen. Below, whether the stack needs a rebase,
     * or is complete.
     */
    private Element stackDialog(PullPopup.Stack popup, PullScreen pull, AppState.OpenRepo open, int width, int height) {
        int dialogWidth = Math.min(Math.max(confirmWidth(width), 76), width - 2);
        int inner = dialogWidth - 4;
        StackRead read = pull.stack();
        Optional<StackPlace> place = pull.head().flatMap(PullRequest::stack);
        // Before the head arrives, the stack read is the one the stacks popup opened the pull request for
        Optional<Stack> stack =
                read.stack().filter(value -> place.isEmpty() || place.get().stack() == value.number());
        List<Line> rows = new ArrayList<>();
        Optional<Line> base = Optional.empty();
        List<Line> notes = new ArrayList<>();
        if (stack.isEmpty()) {
            notes.add(read.failure()
                    .map(message -> failure("Cannot read the stack: " + message))
                    .orElseGet(() -> pending("Asking GitHub for stack #"
                            + place.map(StackPlace::stack).orElse(0))));
        } else {
            Stack shown = stack.get();
            List<Stack.Pull> pulls = shown.topFirst();
            Map<Integer, WorkItem> listed = listedPulls(open);
            boolean facts = pulls.stream()
                    .map(each -> listed.get(each.number()))
                    .anyMatch(item -> item != null
                            && item.state() == WorkItem.State.OPEN
                            && (!reviewWord(item).isEmpty() || shownChecks(item).total() > 0));
            int factsWidth = facts ? REVIEW_WIDTH + CHECKS_MARK_WIDTH : 0;
            int branchWidth = Math.min(24, Math.max(10, inner / 5));
            int titleWidth = Math.max(8, inner - 2 - 2 - 4 - NUMBER_WIDTH - 2 - branchWidth - 9 - factsWidth);
            for (int index = 0; index < pulls.size(); index++) {
                Stack.Pull each = pulls.get(index);
                boolean selected = index == popup.cursor();
                boolean here = each.number() == pull.number();
                List<Span> spans = new ArrayList<>();
                spans.add(marker(selected));
                spans.add(Span.styled(
                        here ? "▸ " : "  ", Style.EMPTY.fg(theme.accent()).bold()));
                spans.add(Span.styled(padLeft(String.valueOf(pulls.size() - index), 2) + "  ", theme.label()));
                spans.add(Span.styled(stackIcon(each), stackStyle(each)));
                spans.add(
                        Span.styled(pad("#" + each.number(), NUMBER_WIDTH), here ? Style.EMPTY.bold() : theme.label()));
                String title = each.title().isEmpty() ? "#" + each.number() : each.title();
                spans.add(Span.raw(pad(fit(title, titleWidth - 1), titleWidth)));
                spans.add(Span.styled(pad(fit(each.head(), branchWidth - 1), branchWidth), referenceStyle()));
                spans.add(Span.styled(pad(stackWord(each), 9), stackStyle(each)));
                Optional.ofNullable(listed.get(each.number()))
                        .filter(item -> facts && each.state() == WorkItem.State.OPEN)
                        .ifPresent(item -> {
                            spans.add(Span.styled(pad(reviewWord(item), REVIEW_WIDTH), reviewStyle(item)));
                            spans.add(checksMark(shownChecks(item), "", CHECKS_MARK_WIDTH));
                        });
                rows.add(selectable(spans, selected, inner));
            }
            base = Optional.of(Line.from(
                    Span.styled("         base  ", theme.label()), Span.styled(shown.base(), referenceStyle())));
            List<Stack.Pull> behind = shown.needsRebase();
            if (shown.complete()) {
                notes.add(line(
                        "✓ Stack complete: every pull request is merged into " + shown.base(),
                        Style.EMPTY.fg(theme.success())));
            } else if (!behind.isEmpty()) {
                String which = behind.stream().map(each -> "#" + each.number()).collect(Collectors.joining(", "));
                notes.addAll(wrap(
                        line(
                                "! " + which + (behind.size() == 1 ? " was" : " were")
                                        + " last updated on an older head of the pull request below: the stack needs a"
                                        + " rebase. gh stack rebase, or Rebase stack on GitHub, fixes it; gh-luna does"
                                        + " not rebase.",
                                Style.EMPTY.fg(theme.warning())),
                        inner));
            }
            read.failure().ifPresent(message -> notes.add(failure("Cannot read the stack again: " + message)));
            if (read.reading()) {
                notes.add(pending("Asking GitHub again"));
            }
        }
        Line keys = padded(Line.from(
                Span.styled(" enter ", theme.keyChip()),
                Span.styled(" open   ", theme.keyLabel()),
                Span.styled(" o ", theme.keyChip()),
                Span.styled(" browser   ", theme.keyLabel()),
                Span.styled(" r ", theme.keyChip()),
                Span.styled(" refresh   ", theme.keyLabel()),
                Span.styled(" esc ", theme.keyChip()),
                Span.styled(" close", theme.keyLabel())));
        // The rows give way first: the notes say what to do, the keys how
        int fixed = (base.isPresent() ? 1 : 0) + (notes.isEmpty() || rows.isEmpty() ? 0 : 1) + notes.size() + 2;
        int room = Math.max(1, height - 2 - 2 - fixed);
        List<Line> all = new ArrayList<>(window(rows, popup.cursor(), room));
        base.ifPresent(all::add);
        if (!notes.isEmpty() && !rows.isEmpty()) {
            all.add(Line.empty());
        }
        all.addAll(notes);
        all.add(Line.empty());
        all.add(keys);
        String title = place.map(at -> " Stack #" + at.stack() + " · #" + pull.number() + " is " + at.position()
                        + " of " + at.size() + " ")
                .or(() -> stack.map(value -> " Stack #" + value.number() + " "))
                .orElse(" Stack ");
        return dialog(title, lines(all))
                .rounded()
                .borderColor(theme.accent())
                .width(dialogWidth)
                .length(all.size() + 2);
    }

    /**
     * The repository's stacks: number, base branch, merged pull requests out of all, the top pull request's title and
     * author, and the stack's age. Open stacks first; the others once {@code c} asks for them.
     */
    private Element stacksDialog(RepoPopup.Stacks popup, int width, int height, Instant now) {
        int dialogWidth = Math.min(Math.max(confirmWidth(width), 80), width - 2);
        int inner = dialogWidth - 4;
        List<Line> rows = new ArrayList<>();
        List<StackClient.Entry> shown = popup.shown();
        int baseWidth = Math.min(16, Math.max(6, inner / 6));
        int authorWidth = Math.min(14, Math.max(8, inner / 7));
        int titleWidth = Math.max(8, inner - 2 - 7 - baseWidth - 8 - authorWidth - AGE_WIDTH);
        for (int index = 0; index < shown.size(); index++) {
            StackClient.Entry entry = shown.get(index);
            Stack stack = entry.stack();
            boolean selected = index == Math.min(popup.cursor(), shown.size() - 1);
            String title = entry.topTitle().isEmpty()
                    ? stack.top().map(top -> "#" + top.number()).orElse("")
                    : entry.topTitle();
            rows.add(selectable(
                    List.of(
                            marker(selected),
                            Span.styled(pad("#" + stack.number(), 7), Style.EMPTY.bold()),
                            Span.styled(pad(fit(stack.base(), baseWidth - 1), baseWidth), referenceStyle()),
                            Span.styled(
                                    pad(stack.merged() + "/" + stack.size(), 8),
                                    stack.complete() ? Style.EMPTY.fg(theme.merged()) : theme.label()),
                            Span.raw(pad(fit(title, titleWidth - 1), titleWidth)),
                            Span.styled(pad(fit(entry.topAuthor(), authorWidth - 1), authorWidth), theme.label()),
                            Span.styled(padLeft(age(entry.createdAt(), now), AGE_WIDTH), theme.label())),
                    selected,
                    inner));
        }
        List<Line> notes = new ArrayList<>();
        if (popup.stacks().isEmpty()) {
            notes.add(popup.failure()
                    .map(message -> failure("Cannot read the stacks: " + message))
                    .orElseGet(() -> pending("Asking GitHub for the stacks")));
        } else {
            if (shown.isEmpty()) {
                notes.add(line(popup.hidden() > 0 ? "No open stack" : "No stack of pull requests", theme.label()));
            }
            if (popup.hidden() > 0) {
                notes.add(line(
                        plural(String.valueOf(popup.hidden()), "merged or closed stack") + " hidden: c shows them",
                        theme.label()));
            }
            if (popup.more()) {
                notes.add(line("GitHub holds more stacks than were read", Style.EMPTY.fg(theme.warning())));
            }
            popup.failure().ifPresent(message -> notes.add(failure("Cannot read the stacks again: " + message)));
        }
        Line keys = padded(Line.from(
                Span.styled(" enter ", theme.keyChip()),
                Span.styled(" open   ", theme.keyLabel()),
                Span.styled(" c ", theme.keyChip()),
                Span.styled(popup.closed() ? " open only   " : " show merged   ", theme.keyLabel()),
                Span.styled(" r ", theme.keyChip()),
                Span.styled(" refresh   ", theme.keyLabel()),
                Span.styled(" esc ", theme.keyChip()),
                Span.styled(" close", theme.keyLabel())));
        int fixed = notes.size() + (notes.isEmpty() || rows.isEmpty() ? 0 : 1) + 2;
        int room = Math.max(1, height - 2 - 2 - fixed);
        List<Line> all = new ArrayList<>(window(rows, popup.cursor(), room));
        if (!notes.isEmpty() && !rows.isEmpty()) {
            all.add(Line.empty());
        }
        all.addAll(notes);
        all.add(Line.empty());
        all.add(keys);
        return dialog(" Stacks of pull requests ", lines(all))
                .rounded()
                .borderColor(theme.accent())
                .width(dialogWidth)
                .length(all.size() + 2);
    }

    /** The pull requests the pull requests tab has read, by number, for the review and the checks they carry. */
    private static Map<Integer, WorkItem> listedPulls(AppState.OpenRepo open) {
        Map<Integer, WorkItem> listed = new HashMap<>();
        if (open.work().pulls().items() instanceof Items.Ready ready) {
            ready.items().forEach(item -> listed.put(item.number(), item));
        }
        return listed;
    }

    /** The state of a stacked pull request as a symbol, as the lists draw it, so it reads without colour too. */
    private static String stackIcon(Stack.Pull pull) {
        return switch (pull.state()) {
            case MERGED -> "◆ ";
            case CLOSED -> "✓ ";
            case OPEN -> pull.draft() ? "◌ " : "● ";
        };
    }

    private static String stackWord(Stack.Pull pull) {
        return switch (pull.state()) {
            case MERGED -> "merged";
            case CLOSED -> "closed";
            case OPEN -> pull.draft() ? "draft" : "open";
        };
    }

    private Style stackStyle(Stack.Pull pull) {
        return switch (pull.state()) {
            case MERGED -> Style.EMPTY.fg(theme.merged());
            case CLOSED -> theme.label();
            case OPEN -> pull.draft() ? theme.label() : Style.EMPTY.fg(theme.success());
        };
    }

    /**
     * The relationships of an issue, or the issues a pull request closes, one row each, or the add form: the relation
     * Tab picks (an issue only), the issue typed, then what Enter can add.
     */
    private Element relationsDialog(
            PullPopup.Relations relations, DetailScreen issue, AppState.OpenRepo open, int width, int height) {
        boolean pull = issue instanceof PullScreen;
        int dialogWidth = Math.min(readerWidth(width), Math.max(confirmWidth(width), 72));
        int inner = dialogWidth - 4;
        RepoRef from = open.repo();
        List<Linked> rows = PullPopup.Relations.rows(issue.linked());
        int room = Math.max(1, height - 2 - 2 - 2);
        List<Element> elements = new ArrayList<>();
        String title;
        int contentRows;
        if (relations.add().isPresent()) {
            PullPopup.Relations.Add add = relations.add().get();
            title = pull ? " Link an issue to #" + issue.number() + " " : " Add to #" + issue.number() + " ";
            elements.add(lineElement(
                    add.switchable()
                            ? Line.from(
                                    Span.styled(" " + pad("Relation", LABEL_WIDTH), theme.label()),
                                    Span.styled("‹ " + relationWord(add.relation()) + " ›", Style.EMPTY.bold()),
                                    Span.styled("  tab changes it", theme.label()))
                            : Line.from(
                                    Span.styled(" " + pad("Relation", LABEL_WIDTH), theme.label()),
                                    Span.styled(relationWord(add.relation()), Style.EMPTY.bold()),
                                    Span.styled("  merging #" + issue.number() + " closes it", theme.label()))));
            List<Span> query =
                    new ArrayList<>(List.of(Span.styled(" " + pad("Issue", LABEL_WIDTH - 1), theme.label())));
            query.addAll(titleLine(add.query(), inner - LABEL_WIDTH - 1, true).spans());
            elements.add(lineElement(Line.from(query)));
            elements.add(lineElement(Line.empty()));
            List<Linked> candidates =
                    add.candidates(from, issue.number(), open.work().issues().allRows(), rows);
            int cursor = add.clampedCursor(candidates.size());
            List<Line> none = candidates.isEmpty()
                    ? List.of(line(" Type an issue number, or words of its title", theme.label()))
                    : List.of();
            IntFunction<Line> row = index -> {
                Linked item = candidates.get(index);
                boolean selected = index == cursor;
                List<Span> spans = new ArrayList<>(List.of(
                        marker(selected),
                        Span.styled(linkedIcon(item), linkedStyle(item)),
                        Span.styled(item.reference(from), referenceStyle())));
                if (!item.title().isBlank()) {
                    spans.add(Span.raw(" " + item.title()));
                }
                return selectable(spans, selected, inner);
            };
            List<Line> shown = windowed(none, candidates.size(), row, List.of(), cursor, Math.max(1, room - 3));
            contentRows = 3 + shown.size() + 2;
            elements.add(lines(shown));
            elements.add(lineElement(Line.empty()));
            List<Span> addChips = new ArrayList<>();
            if (add.switchable()) {
                addChips.addAll(
                        List.of(Span.styled(" tab ", theme.keyChip()), Span.styled(" relation   ", theme.keyLabel())));
            }
            addChips.addAll(List.of(
                    Span.styled(" enter ", theme.keyChip()),
                    Span.styled(" add   ", theme.keyLabel()),
                    Span.styled(" esc ", theme.keyChip()),
                    Span.styled(" back", theme.keyLabel())));
            elements.add(lineElement(padded(Line.from(addChips))));
        } else {
            title = pull ? " Issues #" + issue.number() + " closes " : " Relationships of #" + issue.number() + " ";
            int cursor = relations.clampedCursor(rows.size());
            List<Line> lines = new ArrayList<>();
            if (rows.isEmpty()) {
                lines.add(
                        line(pull ? " Closes no issue yet" : " No parent, sub-issue or dependency yet", theme.label()));
            }
            int referenceWidth = rows.stream()
                    .mapToInt(item -> CharWidth.of(item.reference(from)))
                    .max()
                    .orElse(0);
            for (int index = 0; index < rows.size(); index++) {
                Linked item = rows.get(index);
                boolean selected = index == cursor;
                lines.add(selectable(
                        List.of(
                                marker(selected),
                                Span.styled(linkedIcon(item), linkedStyle(item)),
                                Span.styled(pad(relationWord(item.relation()), RELATION_WIDTH), theme.label()),
                                Span.styled(pad(item.reference(from), referenceWidth + 1), referenceStyle()),
                                Span.raw(" " + item.title())),
                        selected,
                        inner));
            }
            List<Line> shown = window(lines, cursor, room);
            contentRows = shown.size() + 2;
            elements.add(lines(shown));
            elements.add(lineElement(Line.empty()));
            List<Span> chips = new ArrayList<>(
                    List.of(Span.styled(" a ", theme.keyChip()), Span.styled(" add   ", theme.keyLabel())));
            if (!rows.isEmpty()) {
                chips.addAll(List.of(
                        Span.styled(" del ", theme.keyChip()),
                        Span.styled(" remove   ", theme.keyLabel()),
                        Span.styled(" enter ", theme.keyChip()),
                        Span.styled(" open   ", theme.keyLabel())));
            }
            chips.addAll(List.of(Span.styled(" esc ", theme.keyChip()), Span.styled(" close", theme.keyLabel())));
            elements.add(lineElement(padded(Line.from(chips))));
        }
        return popup(title, elements).width(dialogWidth).length(Math.min(height - 2, contentRows + 2));
    }

    /** How a linked item relates to the one on screen, in the words GitHub's sidebar uses. */
    private static String relationWord(Linked.Relation relation) {
        return switch (relation) {
            case CLOSES -> "closes";
            case CLOSED_BY -> "closed by";
            case PARENT -> "parent";
            case SUB_ISSUE -> "sub-issue";
            case BLOCKED_BY -> "blocked by";
            case BLOCKING -> "blocking";
            case DUPLICATE_OF -> "duplicates";
            case MENTIONED_IN -> "mentioned in";
            case MENTIONS -> "mentions";
        };
    }

    /** The commits of the pull request, newest first: hash, headline, author and age. */
    private Element commitsDialog(PullPopup.Commits popup, PullScreen pull, int width, int height) {
        boolean newestOnly = popup.commits().map(List::size).orElse(0) == PullClient.PAGE_LIMIT;
        return commitList(
                popup,
                " #" + pull.number(),
                newestOnly ? " (newest " + PullClient.PAGE_LIMIT + ")" : "",
                Optional.empty(),
                CommitExtras.NONE,
                " Commits ",
                " enter diff · tab all files · o browser · esc close",
                width,
                height);
    }

    /**
     * The commits of a branch, newest first, or the diff of one. The list says when GitHub has more, which a move onto
     * the last commit reads.
     */
    private Element historyDialog(TextSearch search, RepoPopup.History history, boolean cloned, int width, int height) {
        PullPopup.Commits popup = history.shown();
        if (popup.diff().isPresent()) {
            PullPopup.Diff diff = popup.diff().get();
            String title = diff.commit()
                    .map(commit -> " " + fit(commit.headline(), Math.max(8, readerWidth(width) - 8)) + " ")
                    .orElse(" Diff ");
            String subject = " " + refName(history.branch())
                    + diff.commit()
                            .map(commit -> " · " + commit.shortSha() + signedWord(commit))
                            .orElse("");
            return diffDialog(
                    search,
                    diff,
                    subject,
                    title,
                    List.of("↑↓ line", "space range", "o browser", "y copy sha", "←→ file", "esc back"),
                    true,
                    "Asking GitHub for the changed files",
                    width,
                    height);
        }
        Optional<Line> last = history.reading().isPresent()
                ? Optional.of(pending("Asking GitHub for more commits"))
                : history.more()
                        ? Optional.of(line("  More on GitHub: move down to read them", theme.label()))
                        : Optional.empty();
        String tags = !history.filtered()
                ? ""
                : history.tags().reading().isPresent()
                        ? " · reading tags"
                        : history.tags().pages() == 0
                                ? " · tags not read"
                                : history.tags().cut()
                                        ? " · newest " + history.tags().tags().size() + " tags"
                                        : "";
        int room = readerTextWidth(width);
        return commitList(
                popup,
                " " + refName(history.branch()),
                countNote(history) + tags,
                history.filtered() ? searchNote(history, "GitHub") : last,
                new CommitExtras(
                        "GitHub",
                        Optional.of(history.graph()).filter(_ -> history.graphShown() && !history.filtered()),
                        history.names(),
                        Set.of(),
                        history.search()),
                cloned ? " History on GitHub " : " History ",
                searchKeys(
                        history,
                        " enter diff"
                                + (room < 56 ? "" : " · / search")
                                + (cloned ? " · tab clone" : "")
                                + " · b branch"
                                + (room < 84 ? "" : " · c compare")
                                + (room < 72 ? "" : " · g graph")),
                width,
                height);
    }

    /** The keys of a list of commits that / searches: only the ones of the keyword while it is typed. */
    private static List<KeyMap.Hint> searchHints(RepoPopup.CommitLog log, List<KeyMap.Hint> hints) {
        return log.typing()
                ? KeyMap.COMMIT_SEARCH_TYPING_HINTS
                : log.search().isPresent() ? KeyMap.withEscClear(hints) : hints;
    }

    private static String searchKeys(RepoPopup.CommitLog log, String keys) {
        return log.typing()
                ? " enter search · ↑↓ move · esc clear"
                : keys + (log.search().isPresent() ? " · esc clear" : " · esc close");
    }

    /** What follows the count of commits: how many are read, which a search narrows. */
    private static String countNote(RepoPopup.CommitLog log) {
        String more = log.more() ? " so far" : "";
        if (!log.filtered()) {
            return more;
        }
        boolean cut = log.search().get().older().tagsCut();
        return " found · " + log.read().size() + " read" + more
                + (cut ? " · newest " + CommitSearch.TAG_LIMIT + " matching tags" : "");
    }

    /**
     * The row under the commits found: the search under way, why it failed, how to read on, or that only the commits
     * read were searched. Empty without a keyword, and once everything was searched.
     */
    private Optional<Line> searchNote(RepoPopup.CommitLog log, String source) {
        if (!log.filtered()) {
            return Optional.empty();
        }
        CommitSearch.Older older = log.search().get().older();
        if (older.waiting()) {
            return Optional.of(pending("Searching " + source + " for older commits"));
        }
        if (older.failure().isPresent()) {
            return Optional.of(
                    failure("Older commits not searched: " + older.failure().get()));
        }
        if (log.reading().isPresent()) {
            return Optional.of(pending("Asking " + source + " for more commits"));
        }
        if (older.messages()) {
            return older.more()
                    ? Optional.of(line("  More found: move down to read them", theme.label()))
                    : source.equals("GitHub") && older.pages() == CommitClient.SEARCH_PAGES
                            ? Optional.of(line(
                                    "  GitHub's search stops at " + CommitClient.SEARCH_PAGES * PullClient.PAGE_LIMIT
                                            + " commits: narrow the keyword",
                                    Style.EMPTY.fg(theme.warning())))
                            : Optional.empty();
        }
        return log.more()
                ? Optional.of(line(
                        "  Only commits read so far: "
                                + (log.typing() && log.searchable()
                                        ? "enter searches the rest"
                                        : "move down to read more"),
                        Style.EMPTY.fg(theme.warning())))
                : Optional.empty();
    }

    /** A ref as a title shows it: the short hash of a commit, any other name whole. */
    private static String refName(String ref) {
        return ref.matches("[0-9a-f]{40}") ? ref.substring(0, 7) : ref;
    }

    /**
     * What only some lists of commits show.
     *
     * @param source who is asked for the commits
     * @param names the branches and tags on each commit, by its hash
     * @param cut the commits after which a shallow clone has no history
     * @param search the search the commits shown answer
     */
    record CommitExtras(
            String source,
            Optional<CommitGraph> graph,
            Map<String, List<GitLog.Ref>> names,
            Set<String> cut,
            Optional<CommitSearch> search) {

        static final CommitExtras NONE =
                new CommitExtras("GitHub", Optional.empty(), Map.of(), Set.of(), Optional.empty());
    }

    /** The commits of the clone, with the names on them: every branch and tag together, or one of them. */
    private Element cloneGraphDialog(
            TextSearch search, RepoPopup.CloneGraph clone, boolean onGitHub, int width, int height) {
        PullPopup.Commits popup = clone.shown();
        String subject = clone.only()
                .map(ref -> ref.kind() == GitLog.Kind.TAG ? "tag " + ref.name() : ref.name())
                .orElse("every branch and tag");
        if (popup.diff().isPresent()) {
            PullPopup.Diff diff = popup.diff().get();
            return diffDialog(
                    search,
                    diff,
                    " this clone"
                            + diff.commit()
                                    .map(commit -> " · " + commit.shortSha())
                                    .orElse(""),
                    diff.commit()
                            .map(commit -> " " + fit(commit.headline(), Math.max(8, readerWidth(width) - 8)) + " ")
                            .orElse(" Diff "),
                    List.of("↑↓ line", "space range", "o browser", "y copy sha", "←→ file", "esc back"),
                    false,
                    "Asking git for the changed files",
                    width,
                    height);
        }
        Optional<Line> last = clone.reading().isPresent()
                ? Optional.of(pending("Asking git for more commits"))
                : clone.more()
                        ? Optional.of(line("  More in the clone: move down to read them", theme.label()))
                        : clone.cut().isEmpty() || popup.commits().isEmpty()
                                ? Optional.empty()
                                : Optional.of(line(
                                        "  Shallow clone: the commits before the ones marked ! cut are not here",
                                        Style.EMPTY.fg(theme.warning())));
        return commitList(
                popup,
                " " + subject + (clone.cut().isEmpty() ? "" : " · shallow clone"),
                countNote(clone),
                searchNote(clone, "git").or(() -> last.filter(_ -> !clone.filtered() || !clone.more())),
                new CommitExtras(
                        "git",
                        Optional.of(clone.graph()).filter(_ -> clone.graphShown() && !clone.filtered()),
                        clone.names(),
                        clone.cut(),
                        clone.search()),
                " History of this clone ",
                searchKeys(
                        clone,
                        " enter diff"
                                + (readerTextWidth(width) < 56 ? "" : " · / search")
                                + (onGitHub ? " · tab GitHub" : "")
                                + " · b branch"
                                + (readerTextWidth(width) < 72 ? "" : " · g graph")),
                width,
                height);
    }

    /** The branches and tags on a commit in {@code room} columns, as git names them; {@code +2} counts the ones cut. */
    private List<Span> refSpans(List<GitLog.Ref> names, boolean cut, int room) {
        List<Span> spans = new ArrayList<>();
        int used = 0;
        if (cut) {
            spans.add(Span.styled("! cut ", Style.EMPTY.fg(theme.warning()).bold()));
            used += 6;
        }
        for (int index = 0; index < names.size(); index++) {
            GitLog.Ref ref = names.get(index);
            int rest = names.size() - index - 1;
            int free = room - used - (rest > 0 ? 4 : 0) - 1;
            String text = refWord(ref);
            // The first name always shows, cut when it must be
            if (CharWidth.of(text) > free && index > 0 || free < 4) {
                spans.add(Span.styled("+" + (rest + 1) + " ", theme.label()));
                break;
            }
            text = CharWidth.of(text) > free ? fit(text, free).stripTrailing() : text;
            spans.add(Span.styled(text, refStyle(ref)));
            spans.add(Span.raw(" "));
            used += CharWidth.of(text) + 1;
        }
        return spans;
    }

    private static String refWord(GitLog.Ref ref) {
        if (ref.kind() == GitLog.Kind.TAG) {
            return "tag:" + ref.name();
        }
        return ref.head() && ref.kind() != GitLog.Kind.HEAD ? "HEAD→" + ref.name() : ref.name();
    }

    private Style refStyle(GitLog.Ref ref) {
        Color colour = switch (ref.kind()) {
            case HEAD -> theme.accent();
            case LOCAL -> theme.localBranch();
            case REMOTE -> theme.reference();
            case TAG -> theme.warning();
        };
        return ref.head() ? Style.EMPTY.fg(colour).bold() : Style.EMPTY.fg(colour);
    }

    // The commits over time and by person

    /** Rows of the activity popup around the people: the periods, the total, the facts and the keys. */
    private static final int ACTIVITY_HEAD_ROWS = 4;

    /** Rows of the graph besides its bars: what one bar stands for, the axis and its dates. */
    private static final int GRAPH_FRAME_ROWS = 3;

    private static final int MIN_GRAPH_ROWS = 4;

    private static final int MAX_GRAPH_ROWS = 10;

    /** People that must stay in sight under the graph: on a lower terminal the graph goes, as its facts are in words. */
    private static final int MIN_PEOPLE_ROWS = 5;

    /** The widest a bar gets with the gap after it: few weeks would make a wall of bars otherwise. */
    private static final int MAX_BAR_PITCH = 10;

    /**
     * How the activity popup shares its rows.
     *
     * @param graph rows of bars, or 0 without a graph
     * @param gap whether a blank row precedes the people
     * @param people rows left for the people, and for the line that counts those out of sight
     */
    private record ActivityShares(int graph, boolean gap, int people) {

        int rows() {
            return ACTIVITY_HEAD_ROWS + (graph > 0 ? graph + GRAPH_FRAME_ROWS : 0) + (gap ? 1 : 0) + people;
        }
    }

    /** The popup keeps its height from one period to the next, so that only its content changes. */
    private static ActivityShares activityShares(
            RepoPopup.CommitActivity.Figures figures, Activity.Period period, int height) {
        int room = height - 2 - TILE_ROWS;
        int gap = room >= 14 ? 1 : 0;
        int left = room - ACTIVITY_HEAD_ROWS - gap;
        int bars = Math.clamp((left - GRAPH_FRAME_ROWS - MIN_PEOPLE_ROWS + 1) / 3, MIN_GRAPH_ROWS, MAX_GRAPH_ROWS);
        int graph = left - bars - GRAPH_FRAME_ROWS >= MIN_PEOPLE_ROWS ? bars + GRAPH_FRAME_ROWS : 0;
        if (figures.everyone() == 0) {
            return new ActivityShares(0, false, 0);
        }
        int body = Math.min(left, graph + figures.everyone());
        // The last week is one figure: the total says it, and a graph of one bar would not
        boolean drawn = graph > 0 && figures.commits() > 0 && period != Activity.Period.LAST_WEEK;
        return new ActivityShares(drawn ? bars : 0, gap > 0, drawn ? body - graph : body);
    }

    /** How many people the activity popup shows at once. */
    static int peopleRows(RepoPopup.CommitActivity activity, int height) {
        if (activity.figures().isEmpty()) {
            return 0;
        }
        RepoPopup.CommitActivity.Figures figures = activity.figures().get();
        int rows = activityShares(figures, activity.period(), height).people();
        return Math.max(1, figures.people().size() > rows ? rows - 1 : rows);
    }

    /** The first person shown: the scroll, held back so that the last rows stay full. */
    static int firstPerson(RepoPopup.CommitActivity activity, int height) {
        int people = activity.figures().map(figures -> figures.people().size()).orElse(0);
        return Clamp.to(activity.scroll(), people - peopleRows(activity, height));
    }

    private Element commitActivityDialog(RepoPopup.CommitActivity activity, int width, int height) {
        int inner = readerTextWidth(width);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(periodTabs(activity)));
        Optional<Line> trouble = activity.failure()
                .map(message -> failure("Cannot read the commits: " + message))
                .or(() -> activity.counting()
                        ? Optional.of(Line.from(
                                Span.styled("not ready yet", Style.EMPTY.fg(theme.warning())),
                                quiet(", GitHub is counting: r asks again")))
                        : Optional.empty());
        if (activity.figures().isEmpty()) {
            wrap(trouble.orElseGet(() -> pending("Asking GitHub to count the commits")), inner - 1)
                    .forEach(row -> rows.add(lineElement(padded(row))));
        } else {
            figureRows(activity, trouble, inner, height, rows);
        }
        rows.add(lineElement(line(" tab period · ↑↓ scroll · esc close", theme.label())));
        int content = activity.figures()
                .map(figures ->
                        activityShares(figures, activity.period(), height).rows())
                .orElse(rows.size());
        return popup(" Activity ", rows).width(readerWidth(width)).length(Math.min(height - 2, content + TILE_ROWS));
    }

    private Line periodTabs(RepoPopup.CommitActivity activity) {
        List<Span> spans = new ArrayList<>();
        for (Activity.Period period : Activity.Period.values()) {
            String label = switch (period) {
                case LAST_WEEK -> " Week ";
                case LAST_MONTH -> " Month ";
                case LAST_YEAR -> " Year ";
                case ALL -> " All ";
            };
            spans.add(Span.styled(
                    label,
                    period == activity.period()
                            ? Style.EMPTY.fg(theme.accent()).bold().reversed()
                            : theme.label()));
        }
        activity.figures()
                .map(RepoPopup.CommitActivity.Figures::listed)
                .filter(OptionalInt::isPresent)
                .ifPresent(listed -> spans.add(quiet("  GitHub's top " + listed.getAsInt() + " only")));
        if (activity.loading() && activity.figures().isPresent()) {
            spans.add(quiet(" ⋯"));
        }
        return Line.from(spans.toArray(Span[]::new));
    }

    private void figureRows(
            RepoPopup.CommitActivity activity, Optional<Line> trouble, int inner, int height, List<Element> rows) {
        RepoPopup.CommitActivity.Figures figures = activity.figures().get();
        ActivityShares shares = activityShares(figures, activity.period(), height);
        rows.add(lineElement(activityTotal(figures, activity.period(), inner)));
        rows.add(lineElement(trouble.map(AppView::padded).orElseGet(() -> activityFact(figures, activity.period()))));
        if (shares.graph() > 0) {
            weekGraph(figures, inner, shares.graph(), rows);
        }
        if (shares.gap()) {
            rows.add(lineElement(Line.empty()));
        }
        List<Activity.Ranked> people = figures.people();
        int start = firstPerson(activity, height);
        int end = Math.min(people.size(), start + peopleRows(activity, height));
        List<Line> lines = new ArrayList<>(personRows(people, start, end, inner));
        if (end - start < people.size()) {
            lines.add(line(
                    " " + (start + 1) + " to " + end + " of " + plural(grouped(people.size()), "person", "people"),
                    theme.label()));
        }
        rows.add(lines(lines, shares.people()));
    }

    /** The total in words, so that the popup reads without its bars. */
    private Line activityTotal(RepoPopup.CommitActivity.Figures figures, Activity.Period period, int inner) {
        String when = switch (period) {
            case LAST_WEEK -> " in the last week";
            case LAST_MONTH -> " in the last month";
            case LAST_YEAR -> " in the last year";
            case ALL -> " in all";
        };
        if (figures.commits() == 0) {
            return line(" No commit" + (figures.everyone() == 0 ? " yet" : when), theme.label());
        }
        String count = plural(grouped(figures.commits()), "commit");
        String people = plural(grouped(figures.people().size()), "person", "people");
        // Credited: GitHub counts a commit once for each of its co-authors
        String credited = ", credited to " + people;
        boolean fits = CharWidth.of(" " + count + when + credited) <= inner;
        return Line.from(
                Span.styled(" " + count, Style.EMPTY.bold()), Span.raw(when + (fits ? credited : " by " + people)));
    }

    private Line activityFact(RepoPopup.CommitActivity.Figures figures, Activity.Period period) {
        if (period == Activity.Period.LAST_WEEK) {
            return figures.weeks().isEmpty()
                    ? Line.empty()
                    : line(" Counted since Sunday " + figures.weeks().getFirst().start(), theme.label());
        }
        return figures.busiest()
                .map(week -> line(
                        " Busiest week " + week.start() + ", " + plural(grouped(week.commits()), "commit"),
                        theme.label()))
                .orElse(Line.empty());
    }

    /** The commits over time: what one bar stands for, the bars with their highest count, then the dates under them. */
    private void weekGraph(RepoPopup.CommitActivity.Figures figures, int inner, int graphRows, List<Element> rows) {
        List<Activity.Week> weeks = figures.weeks();
        int[] commits = weeks.stream().mapToInt(Activity.Week::commits).toArray();
        // The highest bar is only known once the weeks are shared out: the period's total bounds its width until then
        int least = inner - grouped(figures.commits()).length() - 3;
        int each = weeksPerBar(commits.length, least);
        long[] bars = barHeights(commits, least, graphRows);
        String highest = grouped(Arrays.stream(bars).max().orElse(0));
        int gutter = Math.max(3, highest.length()) + 2;
        int columns = inner - gutter - 1;
        int pitch = Math.clamp(columns / bars.length, 1, MAX_BAR_PITCH);
        int thick = pitch > 2 ? pitch - 1 : pitch;
        long[] cells = new long[bars.length * pitch];
        for (int cell = 0; cell < cells.length; cell++) {
            cells[cell] = cell % pitch < thick ? bars[cell / pitch] : 0;
        }
        List<Line> scale = new ArrayList<>();
        for (int row = 0; row < graphRows; row++) {
            String mark = row == 0 ? highest : row == graphRows - 1 ? "0" : "";
            scale.add(line(padLeft(mark, gutter - 1) + " │", theme.label()));
        }
        rows.add(lineElement(line(" Commits, one bar per " + (each == 1 ? "week" : each + " weeks"), theme.label())));
        rows.add(row(
                        cut(Text.from(scale.toArray(Line[]::new))).length(gutter + 1),
                        sparkline(cells).color(theme.accent()).fill())
                .length(graphRows));
        rows.add(lineElement(line(" ".repeat(gutter) + "└" + "─".repeat(cells.length), theme.label())));
        List<LocalDate> starts = new ArrayList<>();
        for (int bar = 0; bar < bars.length; bar++) {
            starts.add(weeks.get(Math.max(0, commits.length - (bars.length - bar) * each))
                    .start());
        }
        rows.add(lineElement(line(" ".repeat(gutter + 1) + barDates(starts, pitch), theme.label())));
    }

    /** The dates under the bars: each bar's day when it is wide enough, else the months, as many as stay apart. */
    static String barDates(List<LocalDate> starts, int pitch) {
        StringBuilder dates = new StringBuilder();
        boolean days = pitch > MONTH_DAY.format(LocalDate.EPOCH).length();
        for (int bar = 0; bar < starts.size(); bar++) {
            LocalDate start = starts.get(bar);
            int at = bar * pitch;
            boolean first = bar == 0;
            boolean turned = first || !YearMonth.from(start).equals(YearMonth.from(starts.get(bar - 1)));
            String date = days ? MONTH_DAY.format(start) : YearMonth.from(start).toString();
            boolean apart = first || at >= dates.length() + (days ? 1 : date.length());
            if ((days || turned) && apart && (first || at + date.length() <= starts.size() * pitch)) {
                dates.append(" ".repeat(at - dates.length())).append(date);
            }
        }
        return dates.toString();
    }

    /** One row per person: the name, the commits, then a bar against the most active one of the period. */
    private List<Line> personRows(List<Activity.Ranked> people, int start, int end, int inner) {
        if (people.isEmpty()) {
            return List.of();
        }
        int longest = people.stream()
                .mapToInt(ranked -> CharWidth.of(ranked.person().name()))
                .max()
                .orElse(0);
        int nameWidth = Math.min(longest, inner * 2 / 5);
        int most = people.getFirst().commits();
        int countWidth = Math.max(3, grouped(most).length());
        int room = Math.max(1, inner - 1 - nameWidth - 2 - countWidth - 2);
        return people.subList(start, end).stream()
                .map(ranked -> Line.from(
                        Span.raw(" " + fit(ranked.person().name(), nameWidth) + "  "),
                        Span.raw(padLeft(grouped(ranked.commits()), countWidth) + "  "),
                        Span.styled(bar(ranked.commits(), most, room), Style.EMPTY.fg(theme.accent()))))
                .toList();
    }

    /** A bar {@code columns} wide for {@code most}, to an eighth of a column: one commit is never drawn as none. */
    static String bar(int value, int most, int columns) {
        int eighths = (int) Math.max(1, Math.round((double) value * columns * 8 / most));
        String last = eighths % 8 == 0 ? "" : String.valueOf(" ▏▎▍▌▋▊▉".charAt(eighths % 8));
        return "█".repeat(eighths / 8) + last;
    }

    /** Columns of the names in the git details. */
    private static final int DETAIL_WIDTH = 15;

    /** What git knows of the repository, under where the figures come from. */
    private Element gitDetailsDialog(RepoPopup.GitDetails details, int width, int height, Instant now) {
        if (details.shownConfig().isPresent()) {
            return configDialog(details.shownConfig().get(), width, height);
        }
        int inner = Math.min(readerTextWidth(width), 64);
        List<Element> rows = new ArrayList<>();
        if (details.cloned()) {
            rows.add(lineElement(detailTabs(false)));
        }
        details.stats()
                .ifPresentOrElse(
                        stats -> statsRows(stats, details.done(), now).forEach(row -> rows.add(lineElement(row))),
                        () -> {
                            if (details.failure().isEmpty()) {
                                rows.add(lineElement(pending("Reading the statistics")));
                            }
                        });
        details.failure()
                .ifPresent(message -> wrap(failure("Cannot read the statistics: " + message), inner - 1)
                        .forEach(row -> rows.add(lineElement(padded(row)))));
        rows.add(lineElement(line((details.cloned() ? " tab config ·" : "") + " esc close", theme.label())));
        return listDialog(" Git details ", rows, inner, width, height);
    }

    private Line detailTabs(boolean config) {
        Style shown = Style.EMPTY.fg(theme.accent()).bold().reversed();
        return Line.from(
                Span.styled(" Statistics ", config ? theme.label() : shown),
                Span.styled(" Config ", config ? shown : theme.label()));
    }

    /** The configuration of a clone: the file of the setting under the cursor is named under the list. */
    private Element configDialog(RepoPopup.Config config, int width, int height) {
        int inner = readerTextWidth(width);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(detailTabs(true)));
        config.failure()
                .ifPresent(message -> wrap(failure("Cannot read the configuration: " + message), inner - 1)
                        .forEach(row -> rows.add(lineElement(padded(row)))));
        if (config.settings().isEmpty()) {
            if (config.failure().isEmpty()) {
                rows.add(lineElement(pending("Asking git for its configuration")));
            }
            rows.add(lineElement(line(" tab statistics · esc close", theme.label())));
            return listDialog(" Git details ", rows, inner, width, height);
        }
        boolean filtered = config.typing() || !config.filter().isEmpty();
        List<GitSetting> shown = config.shown();
        rows.add(lineElement(
                filtered
                        ? Line.from(
                                Span.styled(" filter  ", theme.label()),
                                Span.styled(
                                        typedText(config.filter(), config.typing(), inner - 28),
                                        Style.EMPTY.fg(theme.accent()).bold()),
                                Span.styled(
                                        "  " + shown.size() + " of "
                                                + config.settings().get().size(),
                                        theme.label()))
                        : line(
                                " " + plural(String.valueOf(shown.size()), "setting")
                                        + " git applies in this clone · ✗ overridden",
                                theme.label())));
        if (shown.isEmpty()) {
            rows.add(lineElement(line(" No setting matches.", theme.label())));
        }
        int room = Math.max(1, readerRows(height) - 4);
        int cursor = Math.min(config.cursor(), Math.max(0, shown.size() - 1));
        int start = windowStart(shown.size(), cursor, room);
        int longest = shown.stream()
                .mapToInt(setting -> CharWidth.of(setting.name()))
                .max()
                .orElse(0);
        int nameWidth = Math.min(longest + 1, Math.max(12, inner * 2 / 5));
        int scopeWidth = 9;
        for (int index = start; index < Math.min(shown.size(), start + room); index++) {
            GitSetting setting = shown.get(index);
            int valueWidth = Math.max(4, inner - 4 - nameWidth - scopeWidth);
            Style value = setting.overridden() ? theme.label() : Style.EMPTY;
            rows.add(lineElement(selectable(
                    List.of(
                            marker(index == cursor),
                            Span.styled(setting.overridden() ? "✗ " : "  ", Style.EMPTY.fg(theme.warning())),
                            Span.styled(
                                    pad(fit(setting.name(), nameWidth - 1), nameWidth),
                                    setting.overridden() ? theme.label() : referenceStyle()),
                            Span.styled(
                                    pad(fit(oneLine(setting.value().orElse("true")), valueWidth - 1), valueWidth),
                                    value),
                            Span.styled(pad(setting.scope(), scopeWidth), theme.label())),
                    index == cursor,
                    inner)));
        }
        config.selected()
                .ifPresent(setting -> rows.add(lineElement(line(
                        fit(
                                " " + setting.scope() + " · " + oneLine(setting.origin())
                                        + (setting.overridden() ? " · overridden by a later value" : ""),
                                inner),
                        theme.label()))));
        rows.add(lineElement(line(
                config.typing()
                        ? " enter keep filter · esc clear"
                        : " / filter · y copy · tab statistics · esc " + (filtered ? "clear" : "close"),
                theme.label())));
        return listDialog(" Git details ", rows, inner, width, height);
    }

    /** A value may hold line breaks and control characters, which would break the row. */
    private static String oneLine(String text) {
        return text.replaceAll("\\p{Cntrl}+", " ");
    }

    private List<Line> statsRows(RepoStats stats, boolean done, Instant now) {
        List<Line> rows = new ArrayList<>();
        String on = stats.branch().map(name -> ", on " + name).orElse(stats.empty() ? "" : ", on a detached commit");
        rows.add(line(" " + (stats.fromClone() ? "From this clone" : "From GitHub") + on, theme.label()));
        if (stats.empty()) {
            rows.add(detail("Commits", Optional.of("none yet"), done));
        } else {
            RepoStats.History history = stats.history();
            rows.add(detail("Commits", history.commits().map(AppView::grouped), done));
            rows.add(detail("First commit", history.first().map(at -> dated(at, now)), done));
            rows.add(detail("Latest commit", stats.latest().map(at -> dated(at, now)), done));
            rows.add(detail("Contributors", history.contributors().map(AppView::grouped), done));
        }
        rows.add(detail(
                "Branches",
                stats.branches()
                        .map(count -> stats.remoteBranches()
                                .map(remote -> grouped(count) + " local, " + grouped(remote) + " remote")
                                .orElse(grouped(count))),
                done));
        rows.add(detail("Tags", stats.tags().map(AppView::grouped), done));
        if (stats.fromClone()) {
            rows.add(detail("Size on disk", stats.size().map(AppView::bytes), done));
        }
        // GitHub may not say it: a row without a value would only raise a question
        if (stats.hash().isPresent() || !done) {
            rows.add(detail(
                    "Hash",
                    stats.hash()
                            .map(hash -> hash.label()
                                    + stats.refStorage()
                                            .map(storage -> " · refs stored as " + storage)
                                            .orElse("")),
                    false));
        }
        if (stats.shallow()) {
            String warning = stats.historyFrom()
                    .map(branch -> "GitHub counted its history, on " + branch)
                    .orElse(done ? "it lacks the history to count" : "asking GitHub for its history");
            rows.add(line(" ! Shallow clone: " + warning, Style.EMPTY.fg(theme.warning())));
        }
        return rows;
    }

    /** A figure by its name: {@code ⋯} while it is read, and why there is none once the read is over. */
    private Line detail(String name, Optional<String> value, boolean done) {
        return Line.from(
                Span.styled(" " + pad(name, DETAIL_WIDTH), theme.label()),
                value.map(Span::raw).orElseGet(() -> Span.styled(done ? "not available" : "⋯", theme.label())));
    }

    private static String grouped(Number count) {
        return String.format(Locale.ROOT, "%,d", count.longValue());
    }

    private String dated(Instant at, Instant now) {
        return at.atZone(clock.getZone()).toLocalDate() + " · " + ago(at, now);
    }

    /** A size as git writes it: {@code 12.3 MiB}. */
    static String bytes(long size) {
        if (size < 1024) {
            return size + " B";
        }
        double value = size;
        int unit = -1;
        while (value >= 1024 && unit < 3) {
            value /= 1024;
            unit++;
        }
        return String.format(Locale.ROOT, "%.1f %siB", value, "KMGT".charAt(unit));
    }

    /** The branches and tags of the clone, to list the commits of one: every one of them together comes first. */
    private Element refPickerDialog(RepoPopup.CloneGraph clone, RepoPopup.RefPicker picker, int width, int height) {
        int inner = Math.min(readerTextWidth(width), 60);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(Line.from(
                Span.styled(" ref  ", theme.label()),
                Span.styled(
                        typedText(picker.filter(), true, inner - 10),
                        Style.EMPTY.fg(theme.accent()).bold()))));
        List<Optional<GitLog.Ref>> choices = clone.choices();
        if (choices.isEmpty()) {
            rows.add(lineElement(line(" No branch or tag matches.", theme.label())));
        }
        int room = Math.max(1, readerRows(height) - 2);
        int cursor = clone.pickerCursor();
        int start = windowStart(choices.size(), cursor, room);
        for (int index = start; index < Math.min(choices.size(), start + room); index++) {
            Optional<GitLog.Ref> choice = choices.get(index);
            String what = choice.map(ref -> switch (ref.kind()) {
                                case HEAD, LOCAL -> ref.head() ? " checked out" : " local";
                                case REMOTE -> " remote";
                                case TAG -> " tag";
                            })
                            .orElse("")
                    + (choice.equals(clone.only()) ? " · shown" : "");
            String name = choice.map(GitLog.Ref::name).orElse("Every branch and tag");
            int nameRoom = Math.max(4, inner - 2 - what.length());
            rows.add(lineElement(selectable(
                    List.of(
                            marker(index == cursor),
                            Span.styled(
                                    CharWidth.of(name) > nameRoom ? fit(name, nameRoom) : name,
                                    choice.map(this::refStyle).orElse(Style.EMPTY.bold())),
                            Span.styled(what, theme.label())),
                    index == cursor,
                    inner)));
        }
        rows.add(lineElement(line(" enter list its commits · esc back", theme.label())));
        return listDialog(" Branches and tags of this clone ", rows, inner, width, height);
    }

    private Element releaseBaseDialog(RepoPopup.ReleaseBase pick, int width, int height) {
        int inner = readerWidth(width) - 2;
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(line("  Head  " + fit(pick.head(), inner - 8), theme.label())));
        rows.add(lineElement(line("  Base  " + fit(pick.base(), inner - 8), theme.label())));
        rows.add(lineElement(Line.empty()));
        int room = Math.max(1, height - 10);
        int start = windowStart(pick.tags().size(), pick.cursor(), room);
        for (int i = start; i < Math.min(start + room, pick.tags().size()); i++) {
            boolean selected = i == pick.cursor();
            rows.add(lineElement(selectable(
                    List.of(marker(selected), Span.raw(fit(pick.tags().get(i), inner - 4))), selected, inner)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(chooseKeys("choose", "compare", "back")));
        return popup(" Compare releases ", rows).width(readerWidth(width)).length(rows.size() + 2);
    }

    /**
     * Two refs compared: the commits of the head that the base lacks, newest first, under how the head stands against the
     * base. Over them, the diff of one commit, or of the whole comparison.
     */
    private Element compareDialog(TextSearch search, RepoPopup.Compare compare, int width, int height) {
        PullPopup.Commits popup = compare.commits();
        String refs = " " + compare.base() + "..." + compare.head();
        if (popup.diff().isPresent()) {
            PullPopup.Diff diff = popup.diff().get();
            String title = diff.commit()
                    .map(commit -> " " + fit(commit.headline(), Math.max(8, readerWidth(width) - 8)) + " ")
                    .orElse(" Compare ");
            String subject = refs
                    + diff.commit()
                            .map(commit -> " · " + commit.shortSha() + signedWord(commit))
                            .orElseGet(() -> compare.comparison()
                                    .filter(Comparison::filesCut)
                                    .map(comparison ->
                                            " · GitHub lists no more than " + Comparison.FILE_LIMIT + " files")
                                    .orElse(""));
            return diffDialog(
                    search,
                    diff,
                    subject,
                    title,
                    List.of("↑↓ line", "space range", "o browser", "y copy sha", "←→ file", "esc back"),
                    true,
                    "Asking GitHub for the changed files",
                    width,
                    height);
        }
        int unread = compare.unread();
        Optional<Line> last = Optional.empty();
        if (compare.reading().isPresent()) {
            last = Optional.of(pending("Asking GitHub for older commits"));
        } else if (unread > 0 && popup.failure().isEmpty()) {
            last = Optional.of(
                    compare.read().isEmpty()
                            ? failure("Incomplete comparison: missing " + unread + " commits")
                            : line(
                                    "  " + plural(String.valueOf(unread), "older commit")
                                            + " on GitHub: move down to read them",
                                    theme.label()));
        }
        String standing = compare.comparison()
                .map(comparison -> " · "
                        + switch (comparison.status()) {
                            case AHEAD -> "ahead";
                            case BEHIND -> "behind";
                            case DIVERGED -> "diverged";
                            case IDENTICAL -> "identical";
                            case UNKNOWN -> "compared";
                        }
                        + (comparison.behind() > 0 ? ", " + comparison.behind() + " behind" : ""))
                .orElse("");
        return commitList(
                popup,
                refs
                        + standing
                        + (compare.comparison().filter(Comparison::filesCut).isPresent()
                                ? " · files may be incomplete"
                                : ""),
                unread > 0 ? " of " + compare.comparison().orElseThrow().total() : "",
                last,
                CommitExtras.NONE,
                " Compare ",
                " enter diff · v files · c base · b head · esc back",
                width,
                height);
    }

    /**
     * A list of commits: hash, headline, author and age.
     *
     * @param more said after the count
     * @param last a row under the commits, such as the read of the next page
     * @param extras what only some lists show: the graph, the branches and tags
     */
    Element commitList(
            PullPopup.Commits popup,
            String subject,
            String more,
            Optional<Line> last,
            CommitExtras extras,
            String title,
            String keys,
            int width,
            int height) {
        int inner = readerWidth(width) - 4;
        Instant now = Instant.now(clock);
        List<Element> elements = new ArrayList<>();
        List<Line> before = new ArrayList<>();
        List<Line> after = new ArrayList<>();
        IntFunction<Line> row = index -> Line.empty();
        int count = 0;
        if (popup.commits().isEmpty()) {
            elements.add(lineElement(line(subject, theme.label())));
            before.add(popup.failure()
                    .map(message -> failure("Cannot read the commits: " + message))
                    .orElseGet(() -> pending("Asking " + extras.source() + " for the commits")));
        } else {
            List<Commit> commits = popup.commits().get();
            Optional<CommitGraph> graph = extras.graph();
            int laneCap = graphLanes(inner);
            int lanes = graph.map(drawn -> Math.min(drawn.width(), laneCap)).orElse(0);
            String cut = graph.filter(drawn -> drawn.width() > laneCap)
                    .map(drawn -> " · graph cut to " + laneCap + " of " + drawn.width() + " lanes")
                    .orElse("");
            elements.add(lineElement(line(
                    subject + " · " + plural(String.valueOf(commits.size()), "commit") + more + cut, theme.label())));
            // A failed next page is told under the commits it follows; a failed first read has none
            if (last.isEmpty()) {
                popup.failure().ifPresent(message -> before.add(failure(message)));
            }
            extras.search()
                    .ifPresent(search ->
                            elements.add(lineElement(filterLine(search.keyword(), search.typing(), List.of(), inner))));
            if (commits.isEmpty()) {
                before.add(
                        line(extras.search().isPresent() ? "No commit read matches." : "No commits.", theme.label()));
            }
            int authorWidth = Math.min(16, Math.max(6, inner / 5));
            boolean signatures =
                    commits.stream().anyMatch(commit -> commit.signature().isPresent());
            int signWidth = signatures ? 2 : 0;
            // A column only when some commit has checks, as signatures and comments
            Map<String, CheckRollup> rollups = popup.rollups().read();
            int checksWidth = commits.stream()
                    .map(commit -> rollups.get(commit.sha()))
                    .filter(rollup -> rollup != null && rollup.any())
                    .mapToInt(rollup -> checksText(rollup).length() + 3)
                    .max()
                    .orElse(0);
            // A column only when some commit has comments: the way to find the ones to read, edit or delete
            int mostComments = commits.stream().mapToInt(Commit::comments).max().orElse(0);
            int commentWidth = mostComments > 0 ? String.valueOf(mostComments).length() + 3 : 0;
            int headlineWidth = Math.max(
                    8,
                    inner
                            - 2
                            - (lanes > 0 ? lanes * 2 : CharWidth.of(COMMIT_ICON))
                            - 8
                            - checksWidth
                            - signWidth
                            - commentWidth
                            - authorWidth
                            - 1
                            - AGE_WIDTH
                            - 1);
            row = index -> {
                Commit commit = commits.get(index);
                boolean selected = index == popup.cursor();
                List<Span> spans = new ArrayList<>();
                spans.add(marker(selected));
                if (lanes > 0) {
                    spans.addAll(graphSpans(graph.get().rows().get(index), lanes));
                } else {
                    spans.add(Span.styled(COMMIT_ICON, theme.label()));
                }
                spans.addAll(List.of(
                        Span.styled(pad(commit.shortSha(), 8), referenceStyle()),
                        checksMark(rollups.getOrDefault(commit.sha(), CheckRollup.NONE), " ", checksWidth),
                        signatures ? signMark(commit) : Span.raw("")));
                // The names take at most half of the headline's column, so it still says what the commit is
                List<Span> names = refSpans(
                        extras.names().getOrDefault(commit.sha(), List.of()),
                        extras.cut().contains(commit.sha()),
                        headlineWidth / 2);
                int left = headlineWidth
                        - names.stream()
                                .mapToInt(name -> CharWidth.of(name.content()))
                                .sum();
                spans.addAll(names);
                spans.addAll(List.of(
                        Span.raw(pad(fit(commit.headline(), left - 1), left)),
                        commentWidth == 0
                                ? Span.raw("")
                                : Span.styled(
                                        pad(commit.comments() > 0 ? "✎ " + commit.comments() : "", commentWidth),
                                        Style.EMPTY.fg(theme.accent())),
                        Span.styled(pad(fit(commit.author(), authorWidth), authorWidth + 1), theme.label()),
                        Span.styled(
                                padLeft(
                                        commit.authoredAt().equals(Instant.EPOCH) ? "" : age(commit.authoredAt(), now),
                                        AGE_WIDTH),
                                theme.label())));
                return selectable(spans, selected, inner);
            };
            count = commits.size();
            last.ifPresent(after::add);
            if (last.isPresent()) {
                popup.failure().ifPresent(message -> after.add(failure(message)));
            }
        }
        // Why the commit under the cursor is or is not verified, which its mark alone cannot say
        Optional<Line> signed = popup.commits()
                .filter(commits -> popup.cursor() >= 0 && popup.cursor() < commits.size())
                .flatMap(commits -> commits.get(popup.cursor()).signature())
                .map(this::signatureLine);
        int room = Math.max(
                1,
                height
                        - 2
                        - 2
                        - 2
                        - (signed.isPresent() ? 1 : 0)
                        - (extras.search().isPresent() && popup.commits().isPresent() ? 1 : 0));
        elements.add(lines(windowed(before, count, row, after, popup.cursor(), room)));
        signed.ifPresent(line -> elements.add(lineElement(line)));
        elements.add(lineElement(line(keys, theme.label())));
        return popup(title, elements).width(readerWidth(width)).length(height - 2);
    }

    /**
     * The rows of {@link #window} over {@code before}, {@code count} rows and {@code after}: only the ones that show are
     * built, as a history grows to thousands of commits.
     */
    static List<Line> windowed(
            List<Line> before, int count, IntFunction<Line> row, List<Line> after, int cursor, int room) {
        int size = before.size() + count + after.size();
        int start = windowStart(size, before.size() + cursor, room);
        List<Line> shown = new ArrayList<>();
        for (int index = start; index < Math.min(size, start + room); index++) {
            int commit = index - before.size();
            shown.add(commit < 0 ? before.get(index) : commit < count ? row.apply(commit) : after.get(commit - count));
        }
        return shown;
    }

    /** The lanes a commit graph may take of {@code inner} columns: past them the headlines have no room left. */
    static int graphLanes(int inner) {
        return Math.max(3, inner / 10);
    }

    /** A row of the commit graph on {@code lanes} lanes: a row that has more ends with {@code …}. */
    private List<Span> graphSpans(CommitGraph.Row row, int lanes) {
        int room = lanes * 2 - 1;
        boolean cut = row.cells().size() > room;
        List<Span> spans = new ArrayList<>();
        for (int index = 0; index < room; index++) {
            CommitGraph.Cell cell = index < row.cells().size() ? row.cells().get(index) : CommitGraph.Cell.BLANK;
            spans.add(
                    cut && index == room - 1
                            ? Span.styled("…", theme.label())
                            : Span.styled(String.valueOf(cell.symbol()), Style.EMPTY.fg(theme.lane(cell.colour()))));
        }
        spans.add(Span.raw(" "));
        return spans;
    }

    /**
     * The checks of a commit, or of a pull request's head, as GitHub's lists show them: {@code lead}, the mark of the
     * rollup and how many passed, padded to the column. A column too narrow for the count shows the mark alone. Nothing
     * shows when there is no check, or while they are not read.
     */
    private Span checksMark(CheckRollup rollup, String lead, int width) {
        if (!rollup.any() || width == 0) {
            return Span.raw(" ".repeat(width));
        }
        String text = lead + checksText(rollup);
        return Span.styled(
                pad(text.length() < width ? text : lead + rollupSymbol(rollup.state()), width),
                rollupStyle(rollup.state()));
    }

    /** The mark of the checks and how many passed: {@code ✓ 4/4}. */
    private static String checksText(CheckRollup rollup) {
        return rollupSymbol(rollup.state()) + " " + rollup.count();
    }

    static String rollupSymbol(CheckRollup.State state) {
        return switch (state) {
            case SUCCESS -> "✓";
            case FAILURE -> "✗";
            case PENDING -> "⋯";
        };
    }

    private Style rollupStyle(CheckRollup.State state) {
        return switch (state) {
            case SUCCESS -> Style.EMPTY.fg(theme.success());
            case FAILURE -> Style.EMPTY.fg(theme.error());
            case PENDING -> Style.EMPTY.fg(theme.warning());
        };
    }

    /** A commit's mark, as GitHub's badge: verified, unverified, or nothing when unsigned. */
    private Span signMark(Commit commit) {
        return commit.signature()
                .map(signature -> switch (signature.state()) {
                    case VERIFIED -> Span.styled("✓ ", Style.EMPTY.fg(theme.success()));
                    case LOCAL_SIGNED, UNAVAILABLE -> Span.styled("? ", theme.label());
                    case LOCAL_UNSIGNED, UNVERIFIED -> Span.styled("! ", Style.EMPTY.fg(theme.warning()));
                    case UNSIGNED -> Span.raw("  ");
                })
                .orElse(Span.raw("  "));
    }

    private Line signatureLine(Signature signature) {
        return switch (signature.state()) {
            case VERIFIED -> line(" ✓ " + signature.describe(), Style.EMPTY.fg(theme.success()));
            case LOCAL_SIGNED, UNAVAILABLE -> line(" ? " + signature.describe(), theme.label());
            case LOCAL_UNSIGNED, UNVERIFIED -> line(" ! " + signature.describe(), Style.EMPTY.fg(theme.warning()));
            case UNSIGNED -> line("   " + signature.describe(), theme.label());
        };
    }

    /** After a commit's hash in a diff's subject: whether it is signed and verified. */
    private static String signedWord(Commit commit) {
        return commit.signature()
                .map(signature -> " · "
                        + switch (signature.state()) {
                            case VERIFIED -> "verified";
                            case LOCAL_SIGNED -> "signed (unchecked)";
                            case UNAVAILABLE -> "signature unavailable";
                            case LOCAL_UNSIGNED, UNSIGNED -> "not signed";
                            case UNVERIFIED -> "unverified";
                        })
                .orElse("");
    }

    /**
     * The lines under the cursor of a diff, after its heading: {@code · App.java line 12}, the range from the mark, or why
     * the range is not one GitHub takes. Nothing when the cursor is on no line of a patch, or when there is no room.
     */
    private Span diffPlace(DiffText.Layout layout, PullPopup.Diff diff, int room) {
        Optional<DiffText.Lines> lines = layout.lines(diff.cursor(), diff.mark());
        String place = lines.map(chosen -> " · " + chosen.words())
                .orElse(diff.mark().isPresent() ? " · a range stays in one hunk of one file" : "");
        if (place.isEmpty() || room < 12) {
            return Span.raw("");
        }
        Style style = lines.isPresent() ? referenceStyle() : Style.EMPTY.fg(theme.warning());
        return Span.styled(fit(place, room), style);
    }

    /**
     * One row of a diff: in its kind's style, except the viewed mark after a file's name, green when viewed and yellow
     * when changed since, so it never reads as part of the name, and a fact of the commit, whose name is a label.
     */
    private List<Span> diffSpans(DiffText.Row row) {
        Style style = diffStyle(row.kind());
        if (row.kind() == DiffText.Kind.INDEX || row.kind() == DiffText.Kind.FILE) {
            String text = row.text().stripTrailing();
            for (String mark : List.of(DiffText.VIEWED, DiffText.CHANGED_SINCE)) {
                if (text.endsWith(mark)) {
                    Color colour = mark.equals(DiffText.VIEWED) ? theme.success() : theme.warning();
                    return List.of(
                            Span.raw(" "),
                            Span.styled(text.substring(0, text.length() - mark.length()), style),
                            Span.styled(mark, Style.EMPTY.fg(colour)));
                }
            }
        }
        if (row.name() > 0 && row.text().length() > row.name() && factKind(row.kind())) {
            return factSpans(row);
        }
        return List.of(Span.raw(" "), Span.styled(row.text(), style));
    }

    private static boolean factKind(DiffText.Kind kind) {
        return switch (kind) {
            case FACT, PASSED, PENDING, FAILED -> true;
            default -> false;
        };
    }

    /**
     * A fact of a commit: its name as a label, like the doctor's, then its text in the plain style. On a check or a
     * signature, only the symbol before the text takes the state's colour, so the row never reads as a line of the
     * patch; the symbol still says the state without colour.
     */
    private List<Span> factSpans(DiffText.Row row) {
        String name = row.text().substring(0, row.name());
        String value = row.text().substring(row.name());
        if (row.kind() == DiffText.Kind.FACT || value.isBlank() || value.charAt(0) == ' ') {
            return List.of(Span.raw(" "), Span.styled(name, theme.label()), Span.raw(value));
        }
        int symbol = value.offsetByCodePoints(0, 1);
        return List.of(
                Span.raw(" "),
                Span.styled(name, theme.label()),
                Span.styled(value.substring(0, symbol), diffStyle(row.kind())),
                Span.raw(value.substring(symbol)));
    }

    private Style diffStyle(DiffText.Kind kind) {
        return switch (kind) {
            case INDEX -> Style.EMPTY;
            case FILE -> Style.EMPTY.fg(theme.accent()).bold();
            case HUNK -> theme.label();
            case ADDED -> Style.EMPTY.fg(theme.success());
            case REMOVED -> Style.EMPTY.fg(theme.error());
            case CONTEXT -> Style.EMPTY;
            case NOTE -> theme.label().italic();
            case CONFLICT -> Style.EMPTY.fg(theme.error()).bold();
            case OURS -> Style.EMPTY.fg(theme.success());
            case BASE -> theme.label();
            case THEIRS -> Style.EMPTY.fg(theme.warning());
            case COMMENT_HEAD -> Style.EMPTY.fg(theme.accent()).bold();
            case COMMENT -> Style.EMPTY;
            case HEADLINE -> Style.EMPTY.bold();
            case MESSAGE -> Style.EMPTY;
            case FACT -> Style.EMPTY;
            case PASSED -> Style.EMPTY.fg(theme.success());
            case PENDING -> Style.EMPTY.fg(theme.warning());
            case FAILED -> Style.EMPTY.fg(theme.error()).bold();
        };
    }

    private static String optionLabel(RepoScope option, PickerState picker) {
        return switch (option) {
            case RepoScope.Personal _ -> RepoScope.label(option, picker.login());
            case RepoScope.Owner owner -> owner.login();
            case RepoScope.Everything _ -> "everything (all repositories, slow)";
            case RepoScope.Local _ -> "local (clones only, no GitHub call)";
            case RepoScope.Starred _ -> "starred (repositories you starred)";
        };
    }

    /**
     * The shortcuts under their headings, one column that scrolls when it is taller than the terminal. The keyword typed
     * after {@code /} narrows them, and its line shows while it is set.
     */
    private Element help(KeyHelp help, int width, int height) {
        List<KeyMap.HelpSection> sections = KeyMap.matching(help.keyword());
        List<HelpRow> rows = new ArrayList<>();
        for (KeyMap.HelpSection section : sections) {
            rows.add(HelpRow.heading(section.title()));
            section.hints().forEach(hint -> rows.add(HelpRow.shortcut(hint)));
        }
        int visible = help.visibleRows(height);
        int first = Math.min(help.scroll(), Math.max(0, rows.size() - visible));
        List<Element> elements = new ArrayList<>();
        int dialogWidth = Math.min(width, 60);
        int cell = dialogWidth - 2;
        if (help.active()) {
            elements.add(lineElement(helpKeyword(help, cell)));
        }
        if (rows.isEmpty()) {
            elements.add(lineElement(Line.from(Span.styled(
                    fit("No shortcut matches \"" + help.keyword() + "\".", cell - 2),
                    Style.EMPTY.fg(theme.warning())))));
            elements.add(lineElement(Line.from(Span.styled(fit("Esc clears the keyword.", cell - 2), theme.label()))));
        }
        for (HelpRow row : rows.subList(first, Math.min(rows.size(), first + visible))) {
            elements.add(lineElement(Line.from(helpCell(row, cell))));
        }
        String title;
        if (help.active()) {
            title = " Keyboard shortcuts · %d of %d "
                    .formatted(KeyMap.hintCount(sections), KeyMap.hintCount(KeyMap.SECTIONS));
        } else if (rows.size() > visible) {
            title = " Keyboard shortcuts · ↑ ↓ scroll · / filter ";
        } else {
            title = " Keyboard shortcuts · / filter ";
        }
        return popup(title, elements).width(dialogWidth).length(elements.size() + 2);
    }

    /** The rows the doctor popup shows at once in a terminal this tall: the borders take two. */
    static int doctorRows(int height) {
        return Math.max(1, height - 2);
    }

    /** The doctor's rows, one column that scrolls when it is taller than the terminal. */
    private Element doctorDialog(Doctor doctor, int width, int height, Instant now) {
        List<DoctorText.Row> rows = DoctorText.rows(doctor, width, height, now);
        int visible = doctorRows(height);
        int first = Math.min(doctor.scroll(), Math.max(0, rows.size() - visible));
        int dialogWidth = Math.min(width, 84);
        int cell = dialogWidth - 4;
        List<Element> elements = new ArrayList<>();
        for (DoctorText.Row row : rows.subList(first, Math.min(rows.size(), first + visible))) {
            elements.add(lineElement(Line.from(doctorCell(row, cell))));
        }
        String title = doctor.reading() && doctor.diagnosis().isPresent() ? " Doctor · reading again… " : " Doctor ";
        if (rows.size() > visible) {
            title = title.stripTrailing() + " · ↑ ↓ scroll ";
        }
        return popup(title, elements).width(dialogWidth).length(elements.size() + 2);
    }

    /** A heading across the row, or a label and its value, coloured by what it means. */
    private List<Span> doctorCell(DoctorText.Row row, int cell) {
        if (row.heading()) {
            return List.of(Span.styled(fit(row.value(), cell), Style.EMPTY.bold()));
        }
        String label = DoctorText.pad(row.label());
        Style style = switch (row.status()) {
            case FACT -> Style.EMPTY;
            case MUTED -> theme.label();
            case PASSED -> Style.EMPTY.fg(theme.success());
            case WARNING -> Style.EMPTY.fg(theme.warning());
            case FAILED -> Style.EMPTY.fg(theme.error()).bold();
        };
        return List.of(
                Span.styled(label, theme.label()),
                Span.styled(fit(row.text(), Math.max(1, cell - label.length())), style));
    }

    /** The keyword typed after {@code /}, with a caret while it takes text and what Enter and Esc do with it. */
    private Line helpKeyword(KeyHelp help, int room) {
        Style accent = Style.EMPTY.fg(theme.accent()).bold();
        String hint = help.typing() ? "  enter keeps it, esc clears it" : "  esc clears it";
        List<Span> spans = new ArrayList<>(List.of(Span.styled("/ ", accent)));
        spans.addAll(typedSpans(help.keyword(), help.typing(), Style.EMPTY, room - 2 - hint.length()));
        spans.add(Span.styled(hint, theme.label()));
        return Line.from(spans);
    }

    /** A heading across the row, or a key in bold with its description after it. */
    private List<Span> helpCell(HelpRow row, int cell) {
        if (row.heading()) {
            return List.of(Span.styled(fit(row.title(), cell), Style.EMPTY.bold()));
        }
        return List.of(
                Span.styled(pad(row.hint().key(), 12), Style.EMPTY.bold().fg(theme.accent())),
                Span.raw(row.hint().label()));
    }

    /** A row of the help popup: a section heading, or one shortcut. */
    private record HelpRow(String title, KeyMap.Hint hint) {

        static HelpRow heading(String title) {
            return new HelpRow(title, null);
        }

        static HelpRow shortcut(KeyMap.Hint hint) {
            return new HelpRow(null, hint);
        }

        boolean heading() {
            return hint == null;
        }
    }

    private Element tooSmall(int width, int height) {
        return column(
                spacer(),
                text("Terminal too small").bold().fg(theme.warning()).centered().length(1),
                text("%d×%d, needs at least %d×%d".formatted(width, height, MIN_WIDTH, MIN_HEIGHT))
                        .dim()
                        .centered()
                        .length(1),
                text("q quit").dim().centered().length(1),
                spacer());
    }

    // Text helpers

    Line field(String label, String value) {
        return Line.from(Span.styled(pad(label, LABEL_WIDTH), theme.label()), Span.raw(value));
    }

    Line field(String label, List<Span> value) {
        List<Span> spans = new ArrayList<>();
        spans.add(Span.styled(pad(label, LABEL_WIDTH), theme.label()));
        spans.addAll(value);
        return Line.from(spans);
    }

    /** Each label in GitHub's colour, separated by commas. */
    List<Span> labelSpans(List<String> names, Map<String, Integer> colors) {
        List<Span> spans = new ArrayList<>();
        for (String name : names) {
            if (!spans.isEmpty()) {
                spans.add(quiet(", "));
            }
            spans.add(Span.styled(name, theme.labelColor(Optional.ofNullable(colors.get(name)))));
        }
        return spans;
    }

    /** {@link #labelSpans} cut to {@code width} cells and padded to it, so the columns after it stay aligned. */
    private List<Span> labelSpans(List<String> names, Map<String, Integer> colors, int width) {
        List<Span> fitted = new ArrayList<>();
        int left = width;
        for (Span span : labelSpans(names, colors)) {
            if (left <= 0) {
                break;
            }
            int cells = CharWidth.of(span.content());
            String shown = cells <= left ? span.content() : fit(span.content(), left);
            fitted.add(Span.styled(shown, span.style()));
            left -= CharWidth.of(shown);
        }
        if (left > 0) {
            fitted.add(Span.raw(" ".repeat(left)));
        }
        return fitted;
    }

    Line failure(String message) {
        return Line.from(Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()), Span.raw(message));
    }

    static Line line(String content, Style style) {
        return Line.from(Span.styled(content, style));
    }

    /** Text cut to its width with an ellipsis, each part keeping its colour. */
    static CutText cut(Text text) {
        return new CutText(text);
    }

    static Element lineElement(Line line) {
        return cut(Text.from(line)).length(1);
    }

    static Element lines(List<Line> lines) {
        return cut(Text.from(lines.toArray(Line[]::new))).fill();
    }

    /** Lines in a block of exactly {@code rows} rows, where two blocks share a popup. */
    static Element lines(List<Line> lines, int rows) {
        return cut(Text.from(lines.toArray(Line[]::new))).length(rows);
    }

    /** Cut to the display width with an ellipsis, then padded: titles may hold wide characters or emoji. */
    static String fit(String value, int width) {
        if (width <= 0) {
            return "";
        }
        String cut = CharWidth.of(value) > width
                ? CharWidth.truncateWithEllipsis(value, width, CharWidth.TruncatePosition.END)
                : value;
        return cut + " ".repeat(Math.max(0, width - CharWidth.of(cut)));
    }

    /** Padded to the display width, never cut: labels and keys are short. */
    static String pad(String value, int width) {
        int gap = width - CharWidth.of(value);
        return gap > 0 ? value + " ".repeat(gap) : value + " ";
    }

    static String padLeft(String value, int width) {
        return " ".repeat(Math.max(0, width - CharWidth.of(value))) + value;
    }

    /** {@code value} cut to {@code width} columns with an ellipsis, never padded. */
    static String cut(String value, int width) {
        return CharWidth.of(value) > width
                ? CharWidth.truncateWithEllipsis(value, Math.max(1, width), CharWidth.TruncatePosition.END)
                : value;
    }

    private static String returnLabel(AppState.OpenRepo left) {
        if (left.work().discussion().isPresent()) return "discussion";
        if (left.work().detailOpen()) return "previous item";
        return "repository";
    }
}

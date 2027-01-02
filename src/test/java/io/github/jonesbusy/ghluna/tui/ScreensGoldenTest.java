package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitRemote;
import io.github.jonesbusy.ghluna.git.GitStash;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.git.GrepMatch;
import io.github.jonesbusy.ghluna.git.MergeConflicts.Report;
import io.github.jonesbusy.ghluna.github.Association;
import io.github.jonesbusy.ghluna.github.AuthorCount;
import io.github.jonesbusy.ghluna.github.BranchPull;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.Family;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.HideReason;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.LabelClient.LabelUses;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.Reaction;
import io.github.jonesbusy.ghluna.github.ReactionTally;
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.github.RepoForks;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.SavedReply;
import io.github.jonesbusy.ghluna.github.Signature;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Whole frames of the dashboard and the repository screen, compared with the files under {@code golden}. Run with
 * {@code -Dgolden.update=true} to rewrite them after a deliberate change, then review the diff.
 */
class ScreensGoldenTest {

    private static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");
    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", Clock.fixed(NOW, ZoneOffset.UTC));
    private static final Path ROOT = Path.of("/work");
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");

    /** The frame the view draws for the model, as plain text. */
    static String frame(AppModel model, int width, int height) {
        // Paths print with the platform separator: the golden frames use "/" everywhere
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, height), width, height))
                .replace('\\', '/');
    }

    static void assertGolden(String name, AppModel model, int width, int height) throws IOException {
        String actual = frame(model, width, height);
        if (Boolean.getBoolean("golden.update")) {
            Files.writeString(Path.of("src/test/resources/golden", name), actual);
        }
        try (InputStream in =
                Objects.requireNonNull(ScreensGoldenTest.class.getResourceAsStream("/golden/" + name), name)) {
            assertEquals(new String(in.readAllBytes(), StandardCharsets.UTF_8), actual);
        }
    }

    private static final CheckRollup CHECKS_PASSED = new CheckRollup(CheckRollup.State.SUCCESS, 4, 4);
    private static final CheckRollup CHECKS_FAILED = new CheckRollup(CheckRollup.State.FAILURE, 3, 12);
    private static final CheckRollup CHECKS_RUNNING = new CheckRollup(CheckRollup.State.PENDING, 1, 3);

    private static AppModel dashboard() {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = model.start() instanceof Effect.Batch batch
                ? batch.effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(effect -> ((Effect.LoadDashboard) effect).requestId())
                        .findFirst()
                        .orElseThrow()
                : 0;
        model.onDashboard(
                id,
                Dashboard.Group.MINE,
                new Items.Ready(List.of(
                        WorkNavigationTest.pull(GH_LUNA, 42, List.of("enhancement"))
                                .withReview(ReviewDecision.APPROVED)
                                .withChecks(CHECKS_PASSED),
                        WorkNavigationTest.pull(GH_LUNA, 43)
                                .withReview(ReviewDecision.REQUIRED)
                                .withChecks(CHECKS_FAILED),
                        WorkNavigationTest.pull(DOTFILES, 5))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(
                id,
                Dashboard.Group.ASSIGNED,
                new Items.Ready(List.of(
                        WorkNavigationTest.issue(DOTFILES, 7),
                        WorkNavigationTest.issue(GH_LUNA, 8),
                        WorkNavigationTest.issue(GH_LUNA, 9),
                        WorkNavigationTest.issue(GH_LUNA, 10))));
        model.onDashboard(
                id,
                Dashboard.Group.REVIEWED,
                new Items.Ready(List.of(WorkNavigationTest.pull(DOTFILES, 100)
                        .withReview(ReviewDecision.CHANGES_REQUESTED)
                        .withChecks(CHECKS_RUNNING))));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        return model;
    }

    private static AppModel insideAClone() {
        Remote remote = new Remote("origin", "git@github.com:octocat/gh-luna.git");
        LocalClone clone = new LocalClone(GH_LUNA, ROOT.resolve("gh-luna"), new Match(remote, GH_LUNA));
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.of(clone), Optional.empty(), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoInfo(
                id, new RepoInfo.Details(GH_LUNA, true, Optional.of(new RepoRef("upstream", "gh-luna")), "main"));
        model.onGitStatus(id, new GitStatus("main", Optional.of("origin/main"), 0, 2, 0, 0));
        model.onPulls(
                id,
                new Items.Ready(List.of(
                        WorkNavigationTest.pull(GH_LUNA, 42, List.of("enhancement", "dependencies"))
                                .withReview(ReviewDecision.APPROVED)
                                .withChecks(CHECKS_PASSED),
                        WorkNavigationTest.pull(GH_LUNA, 43)
                                .withReview(ReviewDecision.REQUIRED)
                                .withChecks(CHECKS_FAILED))));
        model.onIssues(id, new Items.Ready(List.of(WorkNavigationTest.issue(GH_LUNA, 8))));
        model.onRepoDone(id);
        model.onWorkDone(id);
        return model;
    }

    @Test
    void emptyGlobalSearch() throws IOException {
        AppModel model = dashboard();
        model.update(Command.NEXT_TAB);
        assertGolden("search-empty-60x16.txt", model, 60, 16);
    }

    @Test
    void globalSearchResults() throws IOException {
        AppModel model = dashboard();
        model.update(Command.NEXT_TAB);
        Effect.GlobalQuery query = GlobalSearchTest.submit(model, "author:@me");
        model.onGlobalSearch(query.requestId(), new Items.Ready(List.of(IssueFixtures.item(), PullFixtures.item(42))));
        assertGolden("search-80x24.txt", model, 80, 24);
    }

    @Test
    void globalSearchEditedInTheMiddle() throws IOException {
        AppModel model = dashboard();
        model.update(Command.NEXT_TAB);
        model.update(Command.START_FILTER);
        model.update(new Action.Paste("is:issue is:open author:renovate[bot] org:jonesbusy label:dependencies"));
        for (int step = 0; step < " author:renovate[bot] org:jonesbusy label:dependencies".length(); step++) {
            model.update(Command.FOLD);
        }
        assertGolden("search-caret-80x24.txt", model, 80, 24);
        // Longer than the line: both ends are cut around the caret
        assertGolden("search-caret-60x16.txt", model, 60, 16);
    }

    private static AppModel searchWithMarks() {
        RepoRef one = new RepoRef("octocat", "one");
        RepoRef two = new RepoRef("octocat", "two");
        AppModel model = SearchBulkTest.found(
                SearchBulkTest.item(one, WorkItem.Kind.ISSUE, 7, "bug"),
                SearchBulkTest.item(two, WorkItem.Kind.ISSUE, 12),
                SearchBulkTest.item(two, WorkItem.Kind.PULL_REQUEST, 13));
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        return model;
    }

    @Test
    void searchWithMarkedResults() throws IOException {
        assertGolden("search-marked-80x24.txt", searchWithMarks(), 80, 24);
    }

    @Test
    void searchLabelsOfSeveralRepositories() throws IOException {
        AppModel model = searchWithMarks();
        Effect.LoadCommonLabels load = (Effect.LoadCommonLabels) model.update(Command.EDIT_LABELS);
        assertGolden("search-labels-loading-80x24.txt", model, 80, 24);
        model.onLabels(load.requestId(), List.of("bug", "docs", "enhancement"));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertGolden("search-labels-60x16.txt", model, 60, 16);
        assertGolden("search-labels-80x24.txt", model, 80, 24);
        model.update(Command.OPEN);
        assertGolden("search-labels-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void dashboard80x24() throws IOException {
        assertGolden("dashboard-80x24.txt", dashboard(), 80, 24);
    }

    @Test
    void dashboard120x24() throws IOException {
        assertGolden("dashboard-120x24.txt", dashboard(), 120, 24);
    }

    @Test
    void doctor80x24() throws IOException {
        assertGolden("doctor-80x24.txt", DoctorTest.withDoctor(dashboard()), 80, 24);
    }

    @Test
    void doctor120x40() throws IOException {
        assertGolden("doctor-120x40.txt", DoctorTest.withDoctor(dashboard()), 120, 40);
    }

    @Test
    void doctorReading80x24() throws IOException {
        AppModel model = dashboard();
        model.update(Command.DOCTOR);
        assertGolden("doctor-reading-80x24.txt", model, 80, 24);
    }

    @Test
    void helpOverlay80x24() throws IOException {
        AppModel model = dashboard();
        model.update(Command.TOGGLE_HELP, 10, 80, 24);
        assertGolden("help-80x24.txt", model, 80, 24);
    }

    @Test
    void helpFilteredByKeyword80x24() throws IOException {
        AppModel model = dashboard();
        model.update(Command.TOGGLE_HELP, 10, 80, 24);
        model.update(Command.START_FILTER, 10, 80, 24);
        for (char c : "merge".toCharArray()) {
            model.update(new Action.Type(c), 10, 80, 24);
        }
        model.update(Command.OPEN, 10, 80, 24);
        assertGolden("help-filtered-80x24.txt", model, 80, 24);
    }

    @Test
    void quitAwaitingEnter80x24() throws IOException {
        AppModel model = dashboard();
        model.update(Command.QUIT);
        assertGolden("quit-80x24.txt", model, 80, 24);
    }

    @Test
    void dashboardSortedByNewestWithAQualifiedFilter() throws IOException {
        AppModel model = dashboard();
        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.START_FILTER);
        "-repo:dotfiles".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("dashboard-sorted-80x24.txt", model, 80, 24);
    }

    @Test
    void dashboardSortPopup() throws IOException {
        AppModel model = dashboard();
        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        assertGolden("dashboard-sort-popup-80x24.txt", model, 80, 24);
    }

    @Test
    void dashboardWithTheSelectionInTheLastGroup() throws IOException {
        AppModel model = dashboard();
        model.update(Command.PAGE_DOWN);
        model.update(Command.PAGE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertGolden("dashboard-assigned-80x24.txt", model, 80, 24);
    }

    @Test
    void dashboardWithTheSelectionInTheReviewedTile() throws IOException {
        AppModel model = dashboard();
        model.update(Command.PAGE_DOWN);
        model.update(Command.PAGE_DOWN);
        model.update(Command.PAGE_DOWN);
        assertGolden("dashboard-reviewed-80x24.txt", model, 80, 24);
        assertGolden("dashboard-reviewed-60x16.txt", model, 60, 16);
    }

    private static PullDetail readyPull() {
        return PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(
                        PullFixtures.comment("dave", "Looks good to me\nthanks", "2026-12-12T09:00:00Z"),
                        PullFixtures.comment("erin", "Nit: rename this", "2026-12-11T09:00:00Z")),
                List.of(PullFixtures.review("carol", "APPROVED")));
    }

    @Test
    void pullRequest80x24() throws IOException {
        assertGolden("pull-80x24.txt", PullFixtures.openPull(readyPull()), 80, 24);
    }

    /** The author's badge follows their login, in brackets so it reads without colour. */
    @Test
    void pullRequestFromAFirstTimeContributor80x24() throws IOException {
        assertGolden(
                "pull-first-time-contributor-80x24.txt",
                PullFixtures.openPull(fromAn(Association.FIRST_TIME_CONTRIBUTOR)),
                80,
                24);
    }

    @Test
    void pullRequestFromAMember80x24() throws IOException {
        assertGolden("pull-member-80x24.txt", PullFixtures.openPull(fromAn(Association.MEMBER)), 80, 24);
    }

    private static PullDetail fromAn(Association association) {
        return PullFixtures.withComments(
                PullFixtures.clean().withAssociation(association),
                List.of(PullFixtures.comment("dave", "Looks good to me\nthanks", "2026-12-12T09:00:00Z")),
                List.of());
    }

    /** The pull request has arrived with its labels; reviews, checks and comments each say they are on their way. */
    /** Enter on a comment shows it in full, its Markdown laid out and wrapped to the popup. */
    @Test
    void commentInFull80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(), List.of(PullFixtures.comment("dave", """
                        ## Review notes

                        Looks good to me overall, with a few things worth a look before this goes in. See the \
                        [contributing guide](https://example.com/contributing) for the **naming rules**.

                        - Rename `doThing` to something that says what it does
                        - Add a test for the empty case, which the current tests never reach
                        1. Then squash the commits

                        > Is the cache needed at all?

                        ```java
                        int answer = compute(42);
                        ```
                        <!-- bot metadata -->
                        """, "2026-12-12T09:00:00Z")), List.of()));
        // Below the description
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertGolden("pull-comment-80x24.txt", model, 80, 24);
    }

    /**
     * A comment that names an issue of the same repository and a pull request of another: Tab chooses the first, which
     * Enter opens here and o on GitHub. The reference in code stays text.
     */
    @Test
    void commentWithReferences80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(), List.of(PullFixtures.comment("dave", """
                        Fixes #7 and GH-9, as planned in tamboui/tamboui#659.

                        The `#8` in the log is not a reference.
                        """, "2026-12-12T09:00:00Z")), List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        assertGolden("pull-comment-references-80x24.txt", model, 80, 24);
    }

    /**
     * A comment with GitHub addresses: each reads as the short reference GitHub shows, of this repository or another,
     * and still opens its address. The one in code stays as written.
     */
    @Test
    void commentWithLinks80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(), List.of(PullFixtures.comment("dave", """
                        Same crash as https://github.com/octocat/gh-luna/issues/7, reported upstream in \
                        https://github.com/tamboui/tamboui/issues/659#issuecomment-123 and fixed by \
                        https://github.com/tamboui/tamboui/commit/a1b2c3d4e5f6.

                        The log says `https://github.com/octocat/gh-luna/issues/8`.
                        """, "2026-12-12T09:00:00Z")), List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        assertGolden("pull-comment-links-80x24.txt", model, 80, 24);
    }

    /** The new issue editor offers the issues and pull requests after {@code #}, as the comment composer does. */
    @Test
    void newIssueReferenceChoices80x24() throws IOException {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long lists = model.state().open().requestId();
        model.onPulls(lists, new Items.Ready(List.of()));
        model.onIssues(lists, new Items.Ready(List.of()));
        model.update(Command.TAB_ISSUES);
        Effect.LoadIssueTemplates templates = (Effect.LoadIssueTemplates) model.update(Command.FORK);
        model.onIssueTemplates(
                templates.requestId(), new IssueTemplates(List.of(), true, List.of(), PullFixtures.GH_LUNA.fullName()));
        "Crash on an empty list".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        model.update(Command.NEXT_TAB);
        long id = 0;
        for (int codePoint : "Follows #".codePoints().toArray()) {
            if (model.update(new Action.Type(codePoint)) instanceof Effect.LoadReferences load) {
                id = load.requestId();
            }
        }
        model.onReferences(
                id,
                List.of(
                        openIssue(7, "Crash on start"),
                        openIssue(12, "Empty list shows no hint"),
                        openIssue(31, "Slow list on large repositories")));
        assertGolden("new-issue-reference-choices-80x24.txt", model, 80, 24);
    }

    private static WorkItem openIssue(int number, String title) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                PullFixtures.GH_LUNA,
                number,
                title,
                "erin",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/" + number);
    }

    @Test
    void pullRequestStillLoading80x24() throws IOException {
        assertGolden(
                "pull-loading-80x24.txt",
                PullFixtures.openingPull(PullFixtures.labelled("bug", "performance")),
                80,
                24);
    }

    @Test
    void pullRequestStaysReadableAtTheMinimumSize() {
        AppModel model = PullFixtures.openPull(readyPull());
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("#42"), frame);
        assertTrue(frame.contains("Ready to merge"), frame);
        assertTrue(frame.contains("esc"), frame);
        assertTrue(frame.contains("q"), frame);
        assertTrue(frame.contains("Conversation"), "the conversation keeps a tile: " + frame);
        assertTrue(frame.contains("(no description)"), "the description row stays on screen: " + frame);
    }

    @Test
    void pullRequestWithChecks80x24() throws IOException {
        PullDetail detail = PullFixtures.withChecks(
                readyPull(),
                List.of(
                        PullFixtures.check("build", Check.Outcome.FAILING),
                        PullFixtures.check("lint", Check.Outcome.PENDING),
                        PullFixtures.check("unit", Check.Outcome.PASSING),
                        PullFixtures.check("docs", Check.Outcome.NEUTRAL)),
                Optional.empty());
        assertGolden("pull-checks-80x24.txt", PullFixtures.openPull(detail), 80, 24);
    }

    @Test
    void dashboardWithAProposedBulkApproval() throws IOException {
        AppModel model = dashboard();
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        assertGolden("dashboard-bulk-80x24.txt", model, 80, 24);
    }

    @Test
    void theMergeStatusAndTheChecksStayOnScreenAtTheMinimumSize() {
        PullDetail detail = PullFixtures.withChecks(
                readyPull(),
                List.of(
                        PullFixtures.check("build", Check.Outcome.FAILING),
                        PullFixtures.check("lint", Check.Outcome.PASSING)),
                Optional.empty());
        AppModel model = PullFixtures.openPull(detail);
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("Ready to merge"), frame);
        assertTrue(frame.contains("https://github.com/octocat/gh-luna/pull/42"), frame);
        assertTrue(frame.contains("1 failing"), frame);
    }

    @Test
    void mergePopupWithTheRepositorysMethods() throws IOException {
        AppModel model = PullFixtures.openPull(readyPull());
        model.update(Command.MERGE);
        model.update(Command.MOVE_DOWN);
        assertGolden("pull-merge-80x24.txt", model, 80, 24);
        assertGolden("pull-merge-60x16.txt", model, 60, 16);
    }

    @Test
    void approvalAwaitingEnterInAConfirmationPopup() throws IOException {
        AppModel model = PullFixtures.openPull(readyPull());
        model.update(Command.APPROVE);
        assertGolden("pull-proposal-80x24.txt", model, 80, 24);
    }

    @Test
    void titleEditor80x24() throws IOException {
        AppModel model = PullFixtures.openPull(readyPull());
        model.update(Command.EDIT_TITLE);
        model.update(Command.HOME);
        "fix: ".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("pull-title-80x24.txt", model, 80, 24);
    }

    @Test
    void renameAwaitingEnter80x24() throws IOException {
        AppModel model = PullFixtures.openPull(readyPull());
        model.update(Command.EDIT_TITLE);
        " now".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        model.update(Command.OPEN);
        assertGolden("pull-rename-80x24.txt", model, 80, 24);
    }

    @Test
    void labelPicker80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.labelled("bug")));
        AppModel.Effect.LoadLabels load = (AppModel.Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug", "docs", "good first issue", "ui"));
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertGolden("pull-labels-80x24.txt", model, 80, 24);
    }

    @Test
    void labelPickerOffersATypedNameAsANewLabel80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.labelled("bug")));
        AppModel.Effect.LoadLabels load = (AppModel.Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug", "docs", "good first issue", "ui"));
        model.update(Command.START_FILTER);
        "do it".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("pull-labels-new-80x24.txt", model, 80, 24);
    }

    @Test
    void labelDeletionNamesWhatLosesIt80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.labelled("bug")));
        AppModel.Effect.LoadLabels load = (AppModel.Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug", "docs"));
        AppModel.Effect.CountLabelUses count = (AppModel.Effect.CountLabelUses) model.update(Command.DELETE);
        model.onLabelUses(count.requestId(), new LabelUses(4, 8));
        assertGolden("pull-labels-delete-80x24.txt", model, 80, 24);
    }

    @Test
    void assigneePicker80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        AppModel.Effect.LoadAssignees load = (AppModel.Effect.LoadAssignees) model.update(Command.ASSIGNEES);
        model.onAssignees(load.requestId(), List.of("alice", "bob", "carol"));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertGolden("pull-assignees-80x24.txt", model, 80, 24);
        model.update(Command.START_FILTER);
        Effect.LookupLogin search = (Effect.LookupLogin) model.update(new Action.Type('a'));
        model.onLoginSuggestions(search.requestId(), List.of("dana"));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertGolden("pull-assignee-search-80x24.txt", model, 80, 24);
    }

    @Test
    void diff80x24() throws IOException {
        AppModel model = PullFixtures.openPull(readyPull());
        AppModel.Effect.LoadDiff load = (AppModel.Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(
                load.requestId(),
                List.of(
                        new FileDiff(
                                "src/main/java/App.java",
                                "",
                                "modified",
                                2,
                                1,
                                Optional.of(
                                        "@@ -10,4 +10,5 @@ class App {\n     void run() {\n-        old();\n+        thing();\n+        more();\n     }")),
                        new FileDiff("docs/logo.png", "", "added", 0, 0, Optional.empty())));
        assertGolden("pull-diff-80x24.txt", model, 80, 24);
    }

    @Test
    void diffWithConflicts80x24() throws IOException {
        AppModel model = DiffConflictsTest.conflicting();
        AppModel.Effect.LoadDiff load = (AppModel.Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(
                load.requestId(),
                List.of(new FileDiff(
                        "src/App.java",
                        "",
                        "modified",
                        1,
                        1,
                        Optional.of("@@ -1,3 +1,3 @@\n class App {\n-    old();\n+    mine();\n }"))));
        model.onConflicts(load.requestId(), new Report(List.of(DiffConflictsTest.APP), 0), true);
        assertGolden("pull-diff-conflicts-80x24.txt", model, 80, 24);
    }

    @Test
    void commits80x24() throws IOException {
        AppModel model = PullFixtures.openPull(readyPull());
        model.update(Command.VIEW_DIFF);
        AppModel.Effect.LoadCommits load =
                Effects.find(model.update(Command.NEXT_TAB), AppModel.Effect.LoadCommits.class);
        AppModel.Effect checks = model.onCommits(
                load.requestId(),
                List.of(
                        new Commit(
                                "0123456789abcdef",
                                "Add the thing",
                                "alice",
                                NOW.minus(Duration.ofDays(2)),
                                Optional.of(Signature.VERIFIED)),
                        new Commit(
                                "fedcba9876543210",
                                "Fix the review comments on the thing and a very long headline",
                                "bob",
                                NOW.minus(Duration.ofHours(3)),
                                Optional.of(Signature.unverified("unknown_key")))));
        model.onCheckRollups(
                ((AppModel.Effect.LoadCheckRollups) checks).requestId(),
                Map.of(
                        "0123456789abcdef",
                        new CheckRollup(CheckRollup.State.SUCCESS, 4, 4),
                        "fedcba9876543210",
                        new CheckRollup(CheckRollup.State.FAILURE, 3, 4)));
        model.update(Command.MOVE_DOWN);
        assertGolden("pull-commits-80x24.txt", model, 80, 24);

        AppModel.Effect.LoadCommitDiff diff =
                Effects.find(model.update(Command.OPEN), AppModel.Effect.LoadCommitDiff.class);
        model.onDiff(
                diff.requestId(),
                List.of(new FileDiff("src/App.java", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+new"))));
        assertGolden("pull-commit-diff-80x24.txt", model, 80, 24);
    }

    @Test
    void thePopupsStayReadableAtTheMinimumSize() {
        AppModel model = PullFixtures.openPull(readyPull());
        model.update(Command.EDIT_TITLE);
        String tail = " and keep the end of a long title in view";
        tail.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("long title in view"), frame);
        assertTrue(frame.contains("esc"), frame);
        model.update(Command.HOME);
        frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("Add the thing"), frame);
        model.update(Command.CLOSE_OVERLAY);

        AppModel.Effect.LoadLabels labels = (AppModel.Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(
                labels.requestId(),
                IntStream.rangeClosed(1, 30).mapToObj(index -> "label-" + index).toList());
        model.update(Command.END, 10, 60, 16);
        frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("label-9"), frame);
        assertTrue(frame.contains("space tick"), frame);
        model.update(Command.CLOSE_OVERLAY);

        AppModel.Effect.LoadDiff diff = (AppModel.Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(diff.requestId(), List.of(new FileDiff("a.txt", "", "modified", 1, 0, Optional.of("+x"))));
        frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("a.txt"), frame);
        assertTrue(frame.contains("esc close"), frame);

        AppModel.Effect.LoadCommits commits =
                Effects.find(model.update(Command.NEXT_TAB), AppModel.Effect.LoadCommits.class);
        model.onCommits(commits.requestId(), List.of(new Commit("0123456789", "Add the thing", "alice", NOW)));
        frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("0123456 Add the thing"), frame);
        assertTrue(frame.contains("esc close"), frame);
    }

    @Test
    void pullRequestClosingAnIssue80x24() throws IOException {
        AppModel model = PullFixtures.linkedPull(
                List.of(PullFixtures.linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN)));
        assertGolden("pull-linked-80x24.txt", model, 80, 24);
    }

    @Test
    void linkedIssuesToChooseFrom80x24() throws IOException {
        AppModel model = PullFixtures.linkedPull(List.of(
                PullFixtures.linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN),
                PullFixtures.linked(WorkItem.Kind.ISSUE, 9, "Login loop", WorkItem.State.CLOSED),
                new Linked(
                        WorkItem.Kind.ISSUE,
                        new RepoRef("octocat", "other"),
                        3,
                        "Upstream bug",
                        WorkItem.State.OPEN,
                        "https://github.com/octocat/other/issues/3")));
        model.update(Command.LINKED);
        model.update(Command.MOVE_DOWN);
        assertGolden("pull-links-80x24.txt", model, 80, 24);
    }

    @Test
    void linkedAndMentionedItemsToChooseFrom80x24() throws IOException {
        AppModel model = PullFixtures.openingPull(PullFixtures.clean());
        long id = model.state().open().work().pull().orElseThrow().loading().get(PullScreen.Part.COMMENTS);
        model.onPullReviews(id, 42, List.of());
        model.onPullChecks(id, 42, PullDetail.Checks.none());
        AppModel.Effect.ResolveMentions resolve = (AppModel.Effect.ResolveMentions) model.onPullComments(
                id,
                42,
                List.of(PullFixtures.comment("alice", "Waits for tamboui/tamboui#659", "2026-12-01T10:00:00Z")));
        model.onPullEvents(id, 42, List.of());
        model.onPullLinked(
                id,
                42,
                List.of(
                        PullFixtures.linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN),
                        new Linked(
                                WorkItem.Kind.PULL_REQUEST,
                                PullFixtures.GH_LUNA,
                                50,
                                "Rework the start screen",
                                WorkItem.State.MERGED,
                                "https://github.com/octocat/gh-luna/pull/50",
                                Linked.Relation.MENTIONED_IN)));
        model.onMentions(
                resolve.requestId(),
                List.of(new Linked(
                        WorkItem.Kind.ISSUE,
                        new RepoRef("tamboui", "tamboui"),
                        659,
                        "Wide characters in a table cell",
                        WorkItem.State.OPEN,
                        "https://github.com/tamboui/tamboui/issues/659",
                        Linked.Relation.MENTIONS)));
        model.update(Command.LINKED);
        assertGolden("pull-links-mentions-80x24.txt", model, 80, 24);
    }

    @Test
    void issueClosedByAPullRequest80x24() throws IOException {
        AppModel model = IssueFixtures.linkedIssue(
                List.of(PullFixtures.linked(WorkItem.Kind.PULL_REQUEST, 42, "Add the thing", WorkItem.State.MERGED)));
        assertGolden("issue-linked-80x24.txt", model, 80, 24);
    }

    @Test
    void issueWithAParentAndSubIssues80x24() throws IOException {
        AppModel model = IssueFixtures.linkedIssue(familyLinks());
        assertGolden("issue-family-80x24.txt", model, 80, 24);
        model.update(Command.LINKED);
        assertGolden("issue-family-links-80x24.txt", model, 80, 24);
    }

    @Test
    void issueRelationships80x24() throws IOException {
        AppModel model = RelationsTest.issueWith(List.of(
                RelationsTest.PARENT,
                RelationsTest.BLOCKER,
                RelationsTest.relation(15, "Ship 1.0", Linked.Relation.BLOCKING)));
        model.update(Command.RELATIONS);
        model.update(Command.MOVE_DOWN);
        assertGolden("issue-relations-80x24.txt", model, 80, 24);
        model.update(Command.APPROVE);
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        assertGolden("issue-relations-add-80x24.txt", model, 80, 24);
        assertGolden("issue-relations-add-60x16.txt", model, 60, 16);
    }

    private static List<Linked> familyLinks() {
        return List.of(
                relation(
                        PullFixtures.linked(WorkItem.Kind.ISSUE, 31, "Better repository screen", WorkItem.State.OPEN),
                        Linked.Relation.PARENT),
                relation(
                        PullFixtures.linked(WorkItem.Kind.ISSUE, 104, "File explorer", WorkItem.State.CLOSED),
                        Linked.Relation.SUB_ISSUE),
                relation(
                        PullFixtures.linked(WorkItem.Kind.ISSUE, 106, "Block a remote", WorkItem.State.OPEN),
                        Linked.Relation.SUB_ISSUE),
                relation(
                        PullFixtures.linked(WorkItem.Kind.ISSUE, 12, "Read the config first", WorkItem.State.OPEN),
                        Linked.Relation.BLOCKED_BY),
                relation(
                        PullFixtures.linked(WorkItem.Kind.ISSUE, 15, "Ship 1.0", WorkItem.State.OPEN),
                        Linked.Relation.BLOCKING),
                relation(
                        PullFixtures.linked(WorkItem.Kind.ISSUE, 16, "Release notes", WorkItem.State.CLOSED),
                        Linked.Relation.BLOCKING),
                PullFixtures.linked(WorkItem.Kind.PULL_REQUEST, 42, "Add the thing", WorkItem.State.MERGED));
    }

    private static Linked relation(Linked item, Linked.Relation relation) {
        return new Linked(item.kind(), item.repo(), item.number(), item.title(), item.state(), item.url(), relation);
    }

    @Test
    void issue80x24() throws IOException {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(
                        WorkItem.State.OPEN,
                        "",
                        List.of("carol"),
                        List.of("bug", "crash"),
                        "It crashes **every** time."),
                List.of(
                        PullFixtures.comment("dave", "Same here on Linux", "2026-12-12T09:00:00Z"),
                        PullFixtures.comment("erin", "Fixed on main?", "2026-12-11T09:00:00Z")));
        assertGolden("issue-80x24.txt", model, 80, 24);
    }

    @Test
    void issueWithoutCommentsKeepsAShortConversation80x24() throws IOException {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), "It crashes **every** time."),
                List.of());
        assertGolden("issue-no-comments-80x24.txt", model, 80, 24);
    }

    /** Thirty numbered lines: more than a tall terminal's conversation tile holds. */
    private static String longText() {
        StringBuilder text = new StringBuilder("Fixes the login loop.\n");
        for (int line = 1; line <= 30; line++) {
            text.append("\n- Step ").append(line);
        }
        return text.toString();
    }

    @Test
    void longIssueWithoutCommentsFillsTheConversation80x40() throws IOException {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), longText()), List.of());
        assertGolden("issue-long-description-80x40.txt", model, 80, 40);
        // The description takes the rows a smaller terminal leaves free, and keeps the hint that Enter reads the rest
        assertGolden("issue-long-description-80x24.txt", model, 80, 24);
        assertGolden("issue-long-description-60x16.txt", model, 60, 16);
    }

    @Test
    void longDescriptionWithoutCommentsFillsTheConversation80x40() throws IOException {
        AppModel model = PullFixtures.openPull(
                PullFixtures.withComments(PullFixtures.described(longText()), List.of(), List.of()));
        assertGolden("pull-long-description-80x40.txt", model, 80, 40);
        // A comment keeps its whole entry, and the description takes the rows it leaves
        AppModel commented = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.described(longText()),
                List.of(PullFixtures.comment("erin", "Nit: rename this", "2026-12-11T09:00:00Z")),
                List.of()));
        assertGolden("pull-long-description-comment-80x40.txt", commented, 80, 40);
    }

    @Test
    void longConversationScrollsToTheCursor80x24() throws IOException {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), "It crashes **every** time."),
                List.of(
                        PullFixtures.comment("Copilot", "Looks like a null check", "2026-12-12T12:30:00Z"),
                        PullFixtures.comment("dependabot[bot]", "Bumps picocli to 4.8", "2026-12-12T12:10:00Z"),
                        PullFixtures.comment("gina", "Closing in favour of #9", "2026-12-12T12:00:00Z"),
                        PullFixtures.comment("frank", "Still broken on 1.2", "2026-12-12T10:00:00Z"),
                        PullFixtures.comment(
                                "dave",
                                "Same here on Linux.\n\nSteps:\n\n1. Start it\n2. Open a repository\n3. Press q\n"
                                        + "4. Watch it crash\n5. Read the log\n6. Cry",
                                "2026-12-12T09:00:00Z"),
                        PullFixtures.comment("erin", "Fixed on main?", "2026-12-11T09:00:00Z")));
        model.update(Command.MOVE_DOWN);
        assertGolden("issue-long-conversation-80x24.txt", model, 80, 24);
    }

    @Test
    void longDescriptionAndHiddenComment80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.described("Fixes the login loop.\n\nThe token was read twice.\n\n- one\n- two\n- three"),
                List.of(
                        CommentModerateTest.dave(
                                new Comment.Moderation(true, Optional.of(HideReason.OUTDATED), true, true)),
                        PullFixtures.comment("erin", "Nit: rename this", "2026-12-11T09:00:00Z")),
                List.of()));
        model.update(Command.MOVE_DOWN);
        assertGolden("pull-hidden-comment-80x24.txt", model, 80, 24);
    }

    @Test
    void commentPopup80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(CommentModerateTest.dave(new Comment.Moderation(false, Optional.empty(), true, true))),
                List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MODERATE);
        model.update(Command.END);
        assertGolden("pull-comment-actions-80x24.txt", model, 80, 24);
        model.update(Command.OPEN);
        assertGolden("pull-comment-delete-80x24.txt", model, 80, 24);
    }

    @Test
    void reactionPopup80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(CommentModerateTest.dave(new Comment.Moderation(false, Optional.empty(), true, true))),
                List.of()));
        model.update(Command.MOVE_DOWN);
        Effect.LoadReactions load = (Effect.LoadReactions) model.update(Command.REACT);
        assertGolden("pull-reactions-loading-80x24.txt", model, 80, 24);
        model.onReactions(
                load.requestId(),
                new Reactions(
                        "IC_a", Map.of(Reaction.THUMBS_UP, 3, Reaction.EYES, 1), Set.of(Reaction.THUMBS_UP), true));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertGolden("pull-reactions-80x24.txt", model, 80, 24);
        assertGolden("pull-reactions-60x16.txt", model, 60, 16);
        model.update(Command.OPEN);
        assertGolden("pull-reactions-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void reactionsShowUnderTheDescriptionAndTheComments() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.described("Fixes the login loop.")
                        .withReactions(new ReactionTally(
                                Map.of(Reaction.THUMBS_UP, 3, Reaction.HEART, 1, Reaction.ROCKET, 2),
                                Set.of(Reaction.THUMBS_UP))),
                List.of(PullFixtures.comment("dave", "Looks good to me", "2026-12-12T09:00:00Z")
                        .withReactions(new ReactionTally(Map.of(Reaction.HOORAY, 1, Reaction.EYES, 4), Set.of()))),
                List.of()));
        assertGolden("pull-reactions-shown-80x24.txt", model, 80, 24);
        assertGolden("pull-reactions-shown-60x16.txt", model, 60, 16);
    }

    @Test
    void pullRequestOnASmallTerminal60x16() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.described("Fixes the login loop.\n\nThe token was read twice."),
                List.of(PullFixtures.comment("dave", "Looks good to me", "2026-12-12T09:00:00Z")),
                List.of()));
        assertGolden("pull-60x16.txt", model, 60, 16);
    }

    @Test
    void issueStillLoading80x24() throws IOException {
        assertGolden("issue-loading-80x24.txt", IssueFixtures.opening(), 80, 24);
    }

    @Test
    void issueWithALabelChangeAwaitingEnter80x24() throws IOException {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.CLOSED, "completed", List.of(), List.of("bug"), ""), List.of());
        AppModel.Effect.LoadLabels load = (AppModel.Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug", "crash"));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        assertGolden("issue-relabel-80x24.txt", model, 80, 24);
    }

    @Test
    void theIssueStaysReadableAtTheMinimumSize() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("#7"), frame);
        assertTrue(frame.contains("Open"), frame);
        assertTrue(frame.contains("It crashes every time."), frame);
        assertTrue(frame.contains("esc"), frame);
    }

    @Test
    void descriptionEditor80x24() throws IOException {
        AppModel model = PullFixtures.openPull(
                PullFixtures.detail(
                        PullFixtures.described(
                                "## Why\n\nThe loop never ends when the token is rejected, because the retry counter is reset on every pass.\n\nFixes #3")));
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertGolden("pull-description-edit-80x24.txt", model, 80, 24);
    }

    @Test
    void replyComposer80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(PullFixtures.comment(
                        "dave", "Why a loop here?\n\nA stream would read better.", "2026-12-12T09:00:00Z")),
                List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.REPLY);
        "Fair point, done.".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("pull-reply-80x24.txt", model, 80, 24);
    }

    @Test
    void commentPreview80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(PullFixtures.comment(
                        "dave", "Why a loop here?\n\nA stream would read better.", "2026-12-12T09:00:00Z")),
                List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.REPLY);
        model.update(
                new Action.Paste(
                        "Fair point, done in #12.\n\n## Changes\n\n- [x] use a **stream**\n- [ ] `benchmark` it\n\n```java\nlist.stream().map(Item::name).toList();\n```"));
        assertGolden("pull-comment-source-80x24.txt", model, 80, 24);
        model.update(Command.PREVIEW);
        assertGolden("pull-comment-preview-80x24.txt", model, 80, 24);
        assertGolden("pull-comment-preview-60x16.txt", model, 60, 16);
    }

    @Test
    void mentionChoices80x24() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(PullFixtures.comment("dave", "Why a loop here?", "2026-12-12T09:00:00Z")),
                List.of()));
        model.update(Command.CHANGE_SCOPE);
        long id = 0;
        for (int codePoint : "Thanks @".codePoints().toArray()) {
            if (model.update(new Action.Type(codePoint)) instanceof Effect.LoadAssignees load) {
                id = load.requestId();
            }
        }
        model.onAssignees(id, List.of("carol", "dan", "erin"));
        model.update(new Action.Type('d'));
        model.update(Command.MOVE_DOWN);
        assertGolden("pull-mention-choices-80x24.txt", model, 80, 24);
    }

    @Test
    void savedReplies() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CHANGE_SCOPE);
        long id = ((Effect.LoadSavedReplies) model.update(Command.SAVED_REPLIES)).requestId();
        assertGolden("pull-saved-replies-loading-80x24.txt", model, 80, 24);
        model.onSavedRepliesFailure(id, "the token needs the read:user scope. Run gh auth refresh -s read:user");
        assertGolden("pull-saved-replies-failed-80x24.txt", model, 80, 24);
        model.onSavedReplies(
                id,
                List.of(
                        new SavedReply("Thanks", "Thank you!\n\nThis will be in the next release, planned this week."),
                        new SavedReply("Duplicate", "Already reported, see the issue linked here."),
                        new SavedReply("感谢 and a title that is much longer than half of the popup", "Merci")));
        model.update(Command.MOVE_DOWN);
        assertAll(
                () -> assertGolden("pull-saved-replies-60x16.txt", model, 60, 16),
                () -> assertGolden("pull-saved-replies-80x24.txt", model, 80, 24),
                () -> assertGolden("pull-saved-replies-120x24.txt", model, 120, 24));
    }

    @Test
    void emptyCommentRefused80x24() throws IOException {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.SAVE);
        assertGolden("issue-comment-empty-80x24.txt", model, 80, 24);
    }

    @Test
    void branchPicker80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(
                load.requestId(), CloneFixtures.branches("feature/login", "feature/logout", "main", "renovate/maven"));
        "feat".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        model.update(Command.MOVE_DOWN);
        assertGolden("overview-branches-80x24.txt", model, 80, 24);
    }

    @Test
    void branchPickerShowsWhereEachBranchLives80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(
                load.requestId(),
                List.of(
                        new GitBranch("feature/login", true, List.of("origin"), true),
                        GitBranch.local("local-only"),
                        new GitBranch("main", true, List.of("origin", "upstream"), false),
                        new GitBranch("renovate/maven", false, List.of("origin"), false)));
        assertGolden("overview-branches-places-80x24.txt", model, 80, 24);
        assertGolden("overview-branches-places-60x16.txt", model, 60, 16);
    }

    @Test
    void branchPickerTellsEachBranchsPullRequest() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        Effect.LoadBranchPulls ask = (Effect.LoadBranchPulls) model.onBranches(
                load.requestId(),
                List.of(
                        new GitBranch(
                                "feat/branch-picker-cleanup",
                                true,
                                List.of("origin"),
                                true,
                                Optional.empty(),
                                Optional.of("c84e9b1")),
                        new GitBranch("feat/pull-closing-links", false, List.of("origin"), false),
                        GitBranch.local("local-only"),
                        new GitBranch("main", true, List.of("origin", "upstream"), false),
                        new GitBranch("spike", true, List.of("origin"), false, Optional.of("/work/gh-luna-spike"))));
        Instant now = TestClock.FIXED.instant();
        model.onBranchPulls(
                ask.requestId(),
                ask.branches(),
                List.of(
                        new BranchPull(
                                "feat/branch-picker-cleanup",
                                PullFixtures.GH_LUNA,
                                343,
                                "Filter the branch picker by remote or gone and mark every branch shown",
                                WorkItem.State.MERGED,
                                "main",
                                "c84e9b1",
                                "octocat",
                                now.minus(Duration.ofHours(3))),
                        new BranchPull(
                                "feat/pull-closing-links",
                                PullFixtures.GH_LUNA,
                                346,
                                "Link a pull request to the issues it closes",
                                WorkItem.State.OPEN,
                                "main",
                                "b192e8e",
                                "octocat",
                                now.minus(Duration.ofDays(1))),
                        new BranchPull(
                                "spike",
                                PullFixtures.GH_LUNA,
                                12,
                                "Try another layout",
                                WorkItem.State.CLOSED,
                                "main",
                                "0000000",
                                "octocat",
                                now.minus(Duration.ofDays(40)))));
        assertGolden("overview-branches-pulls-80x24.txt", model, 80, 24);
        assertGolden("overview-branches-pulls-140x30.txt", model, 140, 30);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertGolden("overview-branches-pulls-none-80x24.txt", model, 80, 24);
    }

    @Test
    void branchDeletionChoices80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), List.of(new GitBranch("feature/login", true, List.of("origin"), true)));
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(0, 0, 2));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertGolden("overview-branch-delete-80x24.txt", model, 80, 24);
        assertGolden("overview-branch-delete-60x16.txt", model, 60, 16);
        model.update(Command.OPEN);
        assertGolden("overview-branch-delete-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void bulkBranchDeletion80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(
                load.requestId(),
                List.of(
                        new GitBranch("feature/login", true, List.of("origin"), true),
                        GitBranch.local("local-only"),
                        new GitBranch("main", true, List.of("origin"), false),
                        new GitBranch("renovate/maven", false, List.of("origin"), false)));
        model.update(new Action.Type(' '));
        model.update(new Action.Type(' '));
        model.update(Command.MOVE_DOWN);
        model.update(new Action.Type(' '));
        assertGolden("overview-branches-marked-80x24.txt", model, 80, 24);
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(1, 0, 1));
        model.update(Command.END);
        assertGolden("overview-branches-delete-marked-80x24.txt", model, 80, 24);
        model.update(Command.OPEN);
        assertGolden("overview-branches-delete-marked-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void branchPickerFilteredByQualifierWithEveryBranchShownMarked80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(
                load.requestId(),
                List.of(
                        new GitBranch("feature/login", true, List.of("origin"), true),
                        new GitBranch("fix/typo", true, List.of(), true),
                        GitBranch.local("local-only"),
                        new GitBranch("main", true, List.of("origin", "upstream"), false),
                        new GitBranch("renovate/maven", false, List.of("upstream"), false),
                        new GitBranch("spike", true, List.of("origin"), false)));
        "-remote:upstream".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        model.update(Command.MARK_ALL);
        assertGolden("overview-branches-qualified-marked-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        "is:".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("overview-branches-qualifier-suggestions-80x24.txt", model, 80, 24);
    }

    @Test
    void featureBranchBehindOffersAPull80x24() throws IOException {
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("feature", Optional.of("origin/feature"), 0, 1, 0, 0));
        assertGolden("overview-feature-behind-80x24.txt", model, 80, 24);
        model.update(Command.PULL_BRANCH);
        assertGolden("overview-pull-branch-80x24.txt", model, 80, 24);
    }

    @Test
    void branchInAWorktree80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(
                load.requestId(),
                List.of(
                        new GitBranch("side", true, List.of("origin"), false, Optional.of("/work/gh-luna-side")),
                        new GitBranch("main", true, List.of("origin"), false)));
        assertGolden("overview-branches-worktree-80x24.txt", model, 80, 24);
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(0));
        assertGolden("overview-branch-delete-worktree-80x24.txt", model, 80, 24);
    }

    @Test
    void capitalUOnAFeatureBranchChoosesHowToUpdateTheDefaultBranch80x24() throws IOException {
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("feature", Optional.of("origin/feature"), 0, 0, 0, 0));
        model.update(Command.UPDATE_DEFAULT);
        assertGolden("overview-update-default-80x24.txt", model, 80, 24);
    }

    @Test
    void stashes80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 0, 2, 1));
        AppModel.Effect.ReadClone read = (AppModel.Effect.ReadClone) model.update(Command.LOCK);
        model.onStashes(
                read.requestId(),
                List.of(
                        new GitStash(
                                "stash@{0}",
                                Optional.of("main"),
                                "half done",
                                Optional.of(TestClock.FIXED.instant().minusSeconds(7200))),
                        new GitStash(
                                "stash@{1}",
                                Optional.of("feat/y"),
                                "Try another layout",
                                Optional.of(TestClock.FIXED.instant().minusSeconds(3 * 86400)))));
        model.update(Command.OPEN);
        "wip".codePoints().forEach(point -> model.update(new Action.Type(point)));
        assertGolden("stashes-80x24.txt", model, 80, 24);
        assertSmall(model);
    }

    @Test
    void remotes80x24() throws IOException {
        GitStatus status =
                CloneFixtures.clean().withRemotes(List.of(new Remote("origin", "git@github.com:octocat/gh-luna.git")));
        AppModel model = CloneFixtures.insideAClone(
                status,
                new RepoInfo.Details(
                        PullFixtures.GH_LUNA, true, Optional.of(new RepoRef("jenkins-infra", "gh-luna")), "main"));
        AppModel.Effect.ReadClone read = (AppModel.Effect.ReadClone) model.update(Command.REMOTES);
        model.onRemotes(
                read.requestId(),
                List.of(
                        new GitRemote("origin", "git@github.com:octocat/gh-luna.git", Optional.empty(), false),
                        new GitRemote(
                                "work",
                                "https://github.com/work/gh-luna.git",
                                Optional.of("git@github.com:work/gh-luna.git"),
                                false),
                        new GitRemote("release", "git@github.com:release/gh-luna.git", Optional.empty(), true)));
        assertGolden("remotes-80x24.txt", model, 80, 24);
        assertSmall(model);
        model.update(Command.MOVE_DOWN);
        model.update(Command.EDIT_TITLE);
        assertGolden("remote-rename-80x24.txt", model, 80, 24);
        assertSmall(model);
        "-me".codePoints().forEach(point -> model.update(new Action.Type(point)));
        model.update(Command.OPEN);
        assertGolden("remote-rename-confirm-80x24.txt", model, 80, 24);
        assertSmall(model);
    }

    @Test
    void trackDefaultBranch80x24() throws IOException {
        AppModel model =
                CloneFixtures.insideAClone(CloneFixtures.withOrigin(new GitStatus("main", Optional.empty(), 0, 0, 0, 0))
                        .withUntracking(Set.of("main")));
        assertGolden("track-default-80x24.txt", model, 80, 24);
        assertSmall(model);
    }

    @Test
    void worktrees80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        AppModel.Effect.ReadClone read = (AppModel.Effect.ReadClone) model.update(Command.WORKTREES);
        model.onWorktrees(
                read.requestId(),
                List.of(
                        new GitWorktree(
                                CloneFixtures.CLONE,
                                Optional.of("main"),
                                "a".repeat(40),
                                true,
                                Optional.empty(),
                                Optional.empty()),
                        new GitWorktree(
                                Path.of("/work/gh-luna.worktrees/feat-x"),
                                Optional.of("feat/x"),
                                "b".repeat(40),
                                false,
                                Optional.of(""),
                                Optional.empty()),
                        new GitWorktree(
                                Path.of("/tmp/old"),
                                Optional.empty(),
                                "c".repeat(40),
                                false,
                                Optional.empty(),
                                Optional.of("gitdir file points to non-existent location"))),
                List.of("main", "feat/x", "feat/new"));
        model.update(Command.APPROVE);
        "feat/n".codePoints().forEach(point -> model.update(new Action.Type(point)));
        model.update(Command.COMPLETE);
        assertGolden("worktrees-80x24.txt", model, 80, 24);
        assertSmall(model);
    }

    @Test
    void worktreesOverAPullRequest80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        model.onPullDetail(
                PullFixtures.openedPull(model.update(Command.OPEN)),
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.MERGED, false, Optional.empty(), "unknown", false)
                        .withHeadRepo(Optional.of(PullFixtures.GH_LUNA))));
        AppModel.Effect.ReadClone read = (AppModel.Effect.ReadClone) model.update(Command.WORKTREES);
        model.onWorktrees(
                read.requestId(),
                List.of(
                        new GitWorktree(
                                CloneFixtures.CLONE,
                                Optional.of("main"),
                                "a".repeat(40),
                                true,
                                Optional.empty(),
                                Optional.empty()),
                        new GitWorktree(
                                Path.of("/work/gh-luna.worktrees/feature"),
                                Optional.of("feature"),
                                "b".repeat(40),
                                false,
                                Optional.empty(),
                                Optional.empty())),
                List.of("main", "feature"));
        assertGolden("pull-worktrees-80x24.txt", model, 80, 24);
        assertSmall(model);
        model.update(Command.DELETE);
        assertGolden("pull-worktrees-remove-80x24.txt", model, 80, 24);
    }

    @Test
    void worktreesMarkedRemoveAndProgress80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        AppModel.Effect.ReadClone read = (AppModel.Effect.ReadClone) model.update(Command.WORKTREES);
        model.onWorktrees(
                read.requestId(),
                List.of(
                        new GitWorktree(
                                CloneFixtures.CLONE,
                                Optional.of("main"),
                                "a".repeat(40),
                                true,
                                Optional.empty(),
                                Optional.empty()),
                        new GitWorktree(
                                Path.of("/work/gh-luna.worktrees/feat-x"),
                                Optional.of("feat/x"),
                                "b".repeat(40),
                                false,
                                Optional.empty(),
                                Optional.empty()),
                        new GitWorktree(
                                Path.of("/work/gh-luna.worktrees/feat-y"),
                                Optional.of("feat/y"),
                                "d".repeat(40),
                                false,
                                Optional.empty(),
                                Optional.empty()),
                        new GitWorktree(
                                Path.of("/tmp/old"),
                                Optional.empty(),
                                "c".repeat(40),
                                false,
                                Optional.empty(),
                                Optional.of("gitdir file points to non-existent location"))),
                List.of("main", "feat/x", "feat/y"));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertGolden("worktrees-marked-80x24.txt", model, 80, 24);

        model.update(Command.DELETE);
        assertGolden("worktrees-remove-80x24.txt", model, 80, 24);

        AppModel.Effect.ChangeClone change = (AppModel.Effect.ChangeClone) model.update(Command.OPEN);
        model.onCloneProgress(change.requestId(), 1, 2);
        assertGolden("worktrees-progress-80x24.txt", model, 80, 24);
    }

    @Test
    void pushTarget80x24() throws IOException {
        GitStatus status = new GitStatus("feat/x", Optional.of("origin/feat/x"), 2, 0, 0, 0)
                .withRemotes(List.of(
                        new Remote("origin", "git@github.com:octocat/gh-luna.git"),
                        new Remote("upstream", "git@github.com:jenkins-infra/gh-luna.git")))
                .withBlocked(Set.of("upstream"));
        AppModel model = CloneFixtures.insideAClone(status);
        model.update(Command.PUSH);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertGolden("push-target-80x24.txt", model, 80, 24);
        assertSmall(model);
    }

    /** The popup still draws at the smallest size the layout supports. */
    private static void assertSmall(AppModel model) {
        String small = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(small.contains("╭"), small);
    }

    @Test
    void resetAwaitingEnter80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 1, 0, 2, 1));
        model.update(Command.RESET);
        assertGolden("overview-reset-80x24.txt", model, 80, 24);
    }

    @Test
    void upToDateIsInformation80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Action.Command.UPDATE);
        assertGolden("up-to-date-80x24.txt", model, 80, 24);
    }

    @Test
    void overviewOfAGoneRepository80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(
                CloneFixtures.withOrigin(CloneFixtures.clean()), new RepoInfo.Gone(PullFixtures.GH_LUNA));
        assertGolden("overview-gone-80x24.txt", model, 80, 24);
    }

    @Test
    void deleteCloneAwaitingTheName80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(
                CloneFixtures.withOrigin(new GitStatus("main", Optional.of("origin/main"), 1, 0, 2, 1)),
                new RepoInfo.Gone(PullFixtures.GH_LUNA));
        model.update(Action.Command.CLOSE);
        "octocat/gh".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("delete-clone-80x24.txt", model, 80, 24);
    }

    @Test
    void fileViewer80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.OPEN);
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), """
                package demo;

                /** The app. */
                public class App {
                	public static void main(String[] args) {
                		System.out.println("Hello, a line long enough to be cut at the right edge of the viewer");
                	}
                }
                """);
        assertGolden("overview-file-80x24.txt", model, 80, 24);
    }

    @Test
    void fileFinder80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(
                model.state().open().requestId(),
                List.of(
                        "README.md",
                        "pom.xml",
                        "src/main/java/demo/App.java",
                        "src/main/java/demo/AppView.java",
                        "src/test/java/demo/AppTest.java"));
        model.update(Command.START_FILTER);
        "appv".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("overview-find-file-80x24.txt", model, 80, 24);
    }

    @Test
    void textSearch80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.COPILOT);
        "render".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        Effect.SearchFiles search = (Effect.SearchFiles) model.update(Command.OPEN);
        model.onSearch(
                search.requestId(),
                new GrepMatch.Found(
                        List.of(
                                new GrepMatch("src/App.java", 3, "\t\trender(screen);"),
                                new GrepMatch("src/App.java", 12, "\tvoid render(Screen screen) {"),
                                new GrepMatch("README.md", 8, "It can Render nothing yet.")),
                        false));
        model.update(Command.MOVE_DOWN);
        assertGolden("overview-search-80x24.txt", model, 80, 24);
    }

    @Test
    void fileOpenedAtTheLineOfAMatch80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.COPILOT);
        "main".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        Effect.SearchFiles search = (Effect.SearchFiles) model.update(Command.OPEN);
        model.onSearch(
                search.requestId(),
                new GrepMatch.Found(
                        List.of(new GrepMatch("src/App.java", 5, "\tpublic static void main(String[] args) {")),
                        false));
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), """
                package demo;

                /** The app. */
                public class App {
                \tpublic static void main(String[] args) {
                \t\tSystem.out.println("Hello");
                \t}
                }
                """);
        assertGolden("overview-file-at-line-80x24.txt", model, 80, 24);
    }

    @Test
    void pullRequestsWithClosedOnes80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        model.update(Command.CHANGE_SCOPE);
        long id = model.state().open().listsId();
        WorkItem merged = PullFixtures.item(40);
        merged = new WorkItem(
                merged.kind(),
                merged.repo(),
                40,
                "Old change",
                merged.author(),
                WorkItem.State.MERGED,
                false,
                merged.branch(),
                merged.labels(),
                Instant.parse("2026-12-14T10:00:00Z"),
                merged.url());
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42), merged)));
        assertGolden("pulls-closed-80x24.txt", model, 80, 24);
    }

    @Test
    void issuesWithAPinnedOne80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        long id = model.state().open().listsId();
        WorkItem pinned = new WorkItem(
                WorkItem.Kind.ISSUE,
                PullFixtures.GH_LUNA,
                3,
                "Roadmap",
                "alice",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                Instant.parse("2026-09-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/3",
                Map.of(),
                true);
        model.onIssues(id, new Items.Ready(List.of(pinned, IssueFixtures.item())));
        assertGolden("issues-pinned-80x24.txt", model, 80, 24);
    }

    @Test
    void aLargeIssueListReadingOlderIssues80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        List<WorkItem> issues = new ArrayList<>();
        for (int number = 120; number > 100; number--) {
            issues.add(new WorkItem(
                    WorkItem.Kind.ISSUE,
                    PullFixtures.GH_LUNA,
                    number,
                    "Issue " + number,
                    "alice",
                    WorkItem.State.OPEN,
                    false,
                    Optional.empty(),
                    List.of(),
                    TestClock.NOW.minusSeconds(3600L * (121 - number)),
                    "https://github.com/octocat/gh-luna/issues/" + number));
        }
        model.onIssues(
                model.state().open().listsId(),
                new Items.Ready(issues, Optional.empty(), true, 10, false, OptionalInt.of(3047)));
        // The end of the list asks for the older issues: the last row says they are on their way
        model.update(Command.END);
        assertGolden("issues-reading-older-80x24.txt", model, 80, 24);
    }

    @Test
    void issuesWithParentsAndSubIssues80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        long id = model.state().open().listsId();
        WorkItem parent = familyItem(31, "Better repository screen", new Family(Optional.empty(), 4, 3, 0, 1));
        WorkItem child = familyItem(
                106,
                "Block a remote to avoid an accidental push",
                new Family(Optional.of(new Family.Parent(PullFixtures.GH_LUNA, 31)), 0, 0, 1, 0));
        WorkItem elsewhere = familyItem(
                108,
                "Better issues list",
                new Family(Optional.of(new Family.Parent(new RepoRef("octocat", "roadmap"), 2)), 2, 0));
        model.onIssues(id, new Items.Ready(List.of(parent, child, elsewhere, IssueFixtures.item())));
        model.update(Command.MOVE_DOWN);
        assertGolden("issues-sub-issues-80x24.txt", model, 80, 24);
        assertGolden("issues-sub-issues-60x16.txt", model, 60, 16);
        model.update(Command.HOME);
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 120, 24), 120, 24));
        assertTrue(frame.contains("blocking 1 issue"), frame);
        model.update(Command.MOVE_DOWN);
        frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 120, 24), 120, 24));
        assertTrue(frame.contains("sub-issue of #31 · blocked by 1 open issue"), frame);
    }

    @Test
    void issuesShowTheirAssignees() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        WorkItem one = familyItem(31, "Better repository screen", Family.NONE).withAssignees(List.of("octocat"));
        WorkItem several = familyItem(106, "Block a remote to avoid an accidental push", Family.NONE)
                .withAssignees(List.of("a-very-long-login", "bob", "carol"));
        model.onIssues(model.state().open().listsId(), new Items.Ready(List.of(one, several, IssueFixtures.item())));
        model.update(Command.HOME);
        model.update(Command.MOVE_DOWN);
        assertGolden("issues-assignees-120x24.txt", model, 120, 24);
        assertGolden("issues-assignees-80x24.txt", model, 80, 24);
        // Too narrow for the column: the title keeps its cells, and the selected item still names them
        assertGolden("issues-assignees-60x16.txt", model, 60, 16);
    }

    @Test
    void theSelectedTileAndTheOpenPullRequestCountWhatTheAuthorHasOpen() throws IOException {
        AppModel list = CloneFixtures.insideAClone(CloneFixtures.clean());
        list.update(Command.TAB_ISSUES);
        list.onIssues(list.state().open().listsId(), new Items.Ready(List.of(IssueFixtures.item())));
        countAuthor(list);
        assertGolden("issues-author-count-80x24.txt", list, 80, 24);
        assertGolden("issues-author-count-60x16.txt", list, 60, 16);

        AppModel pull = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        countAuthor(pull);
        assertGolden("pull-author-count-80x24.txt", pull, 80, 24);
    }

    private static void countAuthor(AppModel model) {
        long id = Effects.find(model.followAuthor(), AppModel.Effect.LoadAuthorCount.class)
                .requestId();
        model.onAuthorCount(id, Optional.of(new AuthorCount(2, 5)));
    }

    private static WorkItem familyItem(int number, String title, Family family) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                PullFixtures.GH_LUNA,
                number,
                title,
                "alice",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/" + number,
                Map.of(),
                false,
                family);
    }

    @Test
    void issueCloseAwaitingEnter80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        model.update(Command.CLOSE);
        assertGolden("issues-close-80x24.txt", model, 80, 24);
    }

    @Test
    void markdownFileWithAlerts80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("GUIDE.MD", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), """
                # Guide

                > [!NOTE]
                > Read this first.

                > [!TIP]
                > - Press `R` on the overview to read the README.

                > [!IMPORTANT]
                > Nothing is written without a confirmation.

                > [!WARNING]
                > A token is never shown.

                > [!CAUTION]
                > Deleting a clone cannot be undone.

                > A plain quote.
                """);
        assertGolden("markdown-alerts-80x24.txt", model, 80, 24);
    }

    /** Deleted text without its marks, and the language of each fence that names one above its code. */
    @Test
    void markdownFileWithDeletedTextAndCode80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("INSTALL.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), """
                # Install

                Needs ~~Java 21~~ Java 25, in `~/bin` or <del>/opt</del> /usr/local.

                1. Build it
                   ```sh
                   ./mvnw package
                   ```

                ```java
                int answer = 42;
                ```

                ```
                no language
                ```

                > [!TIP]
                > ```yaml
                > theme: mono
                > ```
                """);
        assertGolden("markdown-deleted-code-80x24.txt", model, 80, 24);
    }

    @Test
    void markdownFileWithTables80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("KEYS.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), """
                # Keys

                | Key | Action | Where |
                | :-: | :----- | ----: |
                | `q` | Quit, after asking when a write is running | everywhere |
                | `R` | Read the README | overview |
                | `\\|` | A pipe, escaped | nowhere |

                | Name | Value |
                |------|-------|
                | **bold** | [docs](https://github.com/jonesbusy/gh-luna) |
                """);
        assertGolden("markdown-tables-80x24.txt", model, 80, 24);
    }

    @Test
    void markdownFileWithDetails80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("DASHBOARD.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), """
                This issue lists Renovate updates.<br>Read the docs to learn more.

                ## Detected Dependencies

                <details><summary>github-actions (1)</summary>
                <blockquote>

                <details><summary>.github/workflows/ci.yml (2)</summary>

                 - `actions/checkout v7.0.1`
                 - `actions/setup-java v6.3.0`

                </details>

                </blockquote>
                </details>

                <details><summary>maven (1)</summary>
                <blockquote>

                <details><summary>pom.xml (2)</summary>

                 - `io.quarkus.platform:quarkus-bom 4.0.2`
                 - `dev.tamboui:tamboui-bom 0.7.0`

                </details>

                </blockquote>
                </details>
                """);
        assertGolden("markdown-details-80x24.txt", model, 80, 24);
    }

    @Test
    void markdownFileWithCentredHtml80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("README.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), """
                <h1 align="center">gh-luna</h1>

                <p align="center">
                  A terminal UI for GitHub pull requests and issues.<br>
                  Read-only, keyboard first.
                </p>

                <div align="center">

                [Install](https://github.com/octocat/gh-luna#install) · [Keys](docs/keys.md)

                </div>

                <p>gh-luna reads your pull requests, issues and checks.</p>
                <p align="right">Made with Quarkus</p>
                """);
        assertGolden("markdown-html-80x24.txt", model, 80, 24);
    }

    @Test
    void theNewPopupsStayReadableAtTheMinimumSize() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), CloneFixtures.branches("dev", "main"));
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("dev"), frame);
        assertTrue(frame.contains("enter"), frame);
        model.update(Command.CLOSE_OVERLAY);

        model.onFiles(model.state().open().requestId(), List.of("notes.txt", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), "# gh-luna\n");
        frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("# gh-luna"), frame);
        assertTrue(frame.contains("esc close"), frame);

        AppModel pull = PullFixtures.openPull(PullFixtures.detail(PullFixtures.described("Short")));
        pull.update(Command.OPEN);
        pull.update(Command.EDIT_TITLE);
        frame = Frames.toPlainText(Frames.render(VIEW.render(pull.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("Short"), frame);
        assertTrue(frame.contains("ctrl+s"), frame);
    }

    @Test
    void overview80x24() throws IOException {
        assertGolden("overview-80x24.txt", insideAClone(), 80, 24);
    }

    @Test
    void overviewSideBySideWhenWide() throws IOException {
        assertGolden("overview-120x24.txt", insideAClone(), 120, 24);
    }

    @Test
    void overviewWithTheFilesOfTheClone() throws IOException {
        AppModel model = insideAClone();
        model.onFiles(
                model.state().open().requestId(),
                List.of("README.md", "pom.xml", "src/main/java/App.java", "src/test/java/AppTest.java"));
        model.update(Command.UNFOLD);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertGolden("overview-files-80x24.txt", model, 80, 24);
        assertGolden("overview-files-120x24.txt", model, 120, 24);
    }

    @Test
    void overviewMarksTheChangedFiles() throws IOException {
        AppModel model = insideAClone();
        long id = model.state().open().requestId();
        model.onGitStatus(
                id,
                GitStatus.parse(List.of(
                        "# branch.head main",
                        "# branch.upstream origin/main",
                        "# branch.ab +0 -0",
                        "1 .M N... 100644 100644 100644 abc abc README.md",
                        "1 .D N... 100644 100644 000000 abc abc pom.xml",
                        "1 A. N... 000000 100644 100644 000 abc src/main/java/Api.java",
                        "? src/main/java/Draft.java")));
        model.onFiles(
                id,
                List.of(
                        "README.md",
                        "pom.xml",
                        "src/main/java/App.java",
                        "src/main/java/Api.java",
                        "src/main/java/Draft.java",
                        "src/test/java/AppTest.java"));
        model.update(Command.UNFOLD);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertGolden("overview-changes-80x24.txt", model, 80, 24);
    }

    @Test
    void localChanges80x24() throws IOException {
        AppModel model = insideAClone();
        AppModel.Effect.LoadLocalDiff load = (AppModel.Effect.LoadLocalDiff) model.update(Command.VIEW_DIFF);
        model.onLocalDiff(
                load.requestId(),
                List.of(
                        new FileDiff("README.md", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-# old\n+# gh-luna")),
                        new FileDiff("notes.txt", "", "added", 2, 0, Optional.of("@@ -0,0 +1,2 @@\n+one\n+two"))));
        assertGolden("local-diff-80x24.txt", model, 80, 24);
    }

    @Test
    void overviewWithChangesToCommitAndPush80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(GitStatus.parse(List.of(
                "# branch.head feat/x",
                "# branch.upstream origin/feat/x",
                "# branch.ab +1 -0",
                "1 .M N... 100644 100644 100644 abc abc README.md")));
        assertGolden("overview-git-steps-80x24.txt", model, 80, 24);
    }

    @Test
    void commitForm80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(LocalGitFlowTest.changed());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.CHECKS);
        "Fix the readme".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("overview-commit-80x24.txt", model, 80, 24);
        String small = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(small.contains("Fix the readme") && small.contains("README.md"), small);
    }

    @Test
    void newPullForm80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(LocalGitFlowTest.pushed());
        AppModel.Effect.LoadPullForm load = (AppModel.Effect.LoadPullForm) model.update(Command.FORK);
        model.onPullForm(
                load.requestId(),
                List.of(new RepoPopup.NewPull.Target(PullFixtures.GH_LUNA, "main")),
                Optional.of("## Problem\n\n## Change\n"),
                Optional.of("Add a key"));
        assertGolden("overview-new-pull-80x24.txt", model, 80, 24);
        String small = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 60, 16), 60, 16));
        assertTrue(small.contains("Add a key") && small.contains("Base"), small);
    }

    @Test
    void theFileUnderTheCursorStaysOnScreen() {
        AppModel model = insideAClone();
        List<String> paths = new ArrayList<>();
        for (int index = 10; index < 60; index++) {
            paths.add("file" + index + ".txt");
        }
        model.onFiles(model.state().open().requestId(), paths);
        model.update(Command.END);
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
        assertTrue(frame.contains("file59.txt"), frame);
    }

    @Test
    void pullRequests80x24() throws IOException {
        AppModel model = insideAClone();
        model.update(Command.NEXT_TAB);
        assertGolden("pulls-80x24.txt", model, 80, 24);
    }

    @Test
    void pullRequests120x24() throws IOException {
        AppModel model = insideAClone();
        model.update(Command.NEXT_TAB);
        assertGolden("pulls-120x24.txt", model, 120, 24);
    }

    private static final RepoRef FORK = new RepoRef("octocat", "fork");
    private static final RepoRef OLD = new RepoRef("octocat", "old");

    /** The repository list with a fork and an archived repository: their flags show as words. */
    private static AppModel pickerWithFlags() {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        model.onLocals(id, List.of());
        model.onRemote(
                id,
                new RepoListing.Listed(
                        "octocat",
                        "GH_TOKEN",
                        List.of(GH_LUNA, FORK, OLD),
                        Map.of(FORK, new RepoFlags(true, false), OLD, new RepoFlags(false, true))));
        return model;
    }

    @Test
    void pickerShowsForksAndArchived80x24() throws IOException {
        AppModel model = pickerWithFlags();
        model.update(Command.MOVE_DOWN);
        assertGolden("picker-flags-80x24.txt", model, 80, 24);
    }

    @Test
    void pickerSuggestsTheQualifiersWhileTheFilterIsTyped80x24() throws IOException {
        AppModel model = pickerWithFlags();
        model.update(Command.START_FILTER);
        "is:".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertGolden("picker-filter-suggestions-80x24.txt", model, 80, 24);
    }

    @Test
    void pickerMarksClonesGoneFromGitHub80x24() throws IOException {
        RepoRef deleted = new RepoRef("octocat", "deleted");
        RepoRef archivedFork = new RepoRef("octocat", "old-fork");
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        Remote origin = new Remote("origin", "git@github.com:octocat/deleted.git");
        model.onLocals(
                id,
                List.of(
                        new LocalClone(deleted, ROOT.resolve("deleted"), new Match(origin, deleted)),
                        new LocalClone(GH_LUNA, ROOT.resolve("gh-luna"), new Match(origin, GH_LUNA))));
        model.onRemote(
                id,
                new RepoListing.Listed(
                        "octocat",
                        "GH_TOKEN",
                        List.of(GH_LUNA, archivedFork),
                        Map.of(archivedFork, new RepoFlags(true, true))));
        model.onGone(id, Set.of(deleted));
        assertGolden("picker-gone-80x24.txt", model, 80, 24);
    }

    @Test
    void aGoneAnswerOfAnOlderLoadIsDropped() {
        RepoRef deleted = new RepoRef("octocat", "deleted");
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        model.onGone(id - 1, Set.of(deleted));
        assertTrue(model.state().picker().gone().isEmpty());
        model.onGone(id, Set.of(deleted));
        assertEquals(Set.of(deleted), model.state().picker().gone());
    }

    @Test
    void upstreamChoiceWhenParentAndSourceDiffer80x24() throws IOException {
        AppModel model = pickerWithFlags();
        model.update(Command.MOVE_DOWN);
        Effect.FindUpstream find = (Effect.FindUpstream) model.update(Command.UPSTREAM);
        model.onUpstream(
                find.requestId(),
                new RepoInfo.Details(
                        FORK,
                        true,
                        Optional.of(new RepoRef("someone", "fork")),
                        "main",
                        Optional.of(new RepoRef("origin", "fork")),
                        false));
        assertGolden("upstream-80x24.txt", model, 80, 24);
    }

    @Test
    void forkChoiceWithTheUsersOwnFirst80x24() throws IOException {
        AppModel model = pickerWithFlags();
        model.onOwners(
                model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of("my-org")));
        model.update(Command.MOVE_DOWN);
        Effect.FindForks find = (Effect.FindForks) model.update(Command.FORKS);
        model.onForks(
                find.requestId(),
                RepoForks.of(List.of(
                        new RepoRef("stranger", "gh-luna"),
                        new RepoRef("my-org", "gh-luna"),
                        new RepoRef("octocat", "gh-luna-fork"),
                        new RepoRef("OctoCat", "gh-luna-2"))));
        assertGolden("forks-80x24.txt", model, 80, 24);
    }

    @Test
    void fiftyForksScrollWithTheCursor80x24() throws IOException {
        AppModel model = pickerWithFlags();
        model.update(Command.MOVE_DOWN);
        Effect.FindForks find = (Effect.FindForks) model.update(Command.FORKS);
        List<RepoRef> forks = new ArrayList<>();
        for (int index = 1; index <= 50; index++) {
            forks.add(new RepoRef("user" + index, "gh-luna"));
        }
        model.onForks(find.requestId(), RepoForks.of(forks));
        for (int step = 0; step < 30; step++) {
            model.update(Command.MOVE_DOWN);
        }
        assertGolden("forks-scrolled-80x24.txt", model, 80, 24);
    }
}

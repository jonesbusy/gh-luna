package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.Comparison;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Two refs compared on GitHub, from the commit history: c picks the base, b the head, from branches and tags. */
class CompareRefsTest {

    private static final BranchClient.BranchPage BRANCHES = new BranchClient.BranchPage(
            List.of(
                    new Branch("feat/picker", Optional.of(new Branch.Gap(3, 1))),
                    new Branch("main", Optional.of(new Branch.Gap(0, 0))),
                    new Branch("fix/typo", Optional.of(new Branch.Gap(0, 12)))),
            false);

    private static final Tag.Page TAGS = new Tag.Page(
            List.of(
                    Tag.onGitHub("v1.1.0", "1111111aaaa", Optional.of(TestClock.NOW), true),
                    Tag.onGitHub("v1.0.0", "2222222bbbb", Optional.of(TestClock.NOW), false)),
            false);

    private static final FileDiff FILE =
            new FileDiff("README.md", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+new"));

    private static Commit commit(int index) {
        return new Commit(
                "%07d".formatted(index) + "abcdef0123456789",
                "Change number " + index,
                index % 2 == 0 ? "alice" : "bob",
                TestClock.NOW.minus(Duration.ofHours(index)));
    }

    /** Commits {@code from} (newest) down to {@code from + count - 1}. */
    private static List<Commit> commits(int from, int count) {
        return IntStream.range(from, from + count)
                .mapToObj(CompareRefsTest::commit)
                .toList();
    }

    private static Comparison comparison(List<Commit> newest, int total) {
        return new Comparison(Comparison.Status.DIVERGED, total, 4, total, "base0sha", newest, List.of(FILE));
    }

    private static RepoPopup popup(AppModel model) {
        return model.state().open().work().popup().orElseThrow();
    }

    private static <T extends Effect> T find(Effect effect, Class<T> kind) {
        return assertInstanceOf(Effect.Batch.class, effect).effects().stream()
                .filter(kind::isInstance)
                .map(kind::cast)
                .findFirst()
                .orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    /** A clone's history of feat/picker, read. */
    private static AppModel historyOfFeature() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory main = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(main.requestId(), new CommitClient.CommitPage(commits(0, 3), false));
        Effect.LoadGitHubBranches branches = (Effect.LoadGitHubBranches) model.update(Command.BRANCHES);
        model.onGitHubBranches(branches.requestId(), BRANCHES);
        type(model, "feat/picker");
        Effect.LoadHistory feature = (Effect.LoadHistory) model.update(Command.OPEN);
        model.onHistory(feature.requestId(), new CommitClient.CommitPage(commits(0, 3), false));
        return model;
    }

    /** c in the history of feat/picker, its branches and tags read. */
    private static AppModel pickingBase() {
        AppModel model = historyOfFeature();
        Effect pick = model.update(Command.CHANGE_SCOPE);
        Effect.LoadGitHubBranches branches = find(pick, Effect.LoadGitHubBranches.class);
        model.onGitHubBranches(branches.requestId(), BRANCHES);
        model.onGitHubTags(find(pick, Effect.LoadTags.class).requestId(), TAGS);
        return model;
    }

    /** main...feat/picker compared, the newest {@code read} of {@code total} commits read. */
    private static AppModel compared(int read, int total) {
        AppModel model = pickingBase();
        Effect.LoadCompare load = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));
        // The checks of the commits answer too, so the comparison is whole
        if (model.onComparison(load.requestId(), comparison(commits(0, read), total))
                instanceof Effect.LoadCheckRollups rollups) {
            model.onCheckRollups(
                    rollups.requestId(),
                    rollups.shas().stream().collect(Collectors.toMap(sha -> sha, sha -> CheckRollup.NONE)));
        }
        return model;
    }

    @Test
    void anEmptyOlderPageDoesNotHideMissingCommits() {
        AppModel model = compared(2, 5);
        Effect.LoadCompareCommits load = assertInstanceOf(Effect.LoadCompareCommits.class, model.update(Command.END));
        model.onCompareCommits(load.requestId(), List.of());
        RepoPopup.Compare compare = (RepoPopup.Compare) popup(model);
        assertEquals(3, compare.unread());
        assertTrue(compare.commits().failure().orElseThrow().contains("Incomplete"));
    }

    @Test
    void cInTheHistoryAsksGitHubForItsBranchesAndTagsUnderOneRequest() {
        AppModel model = historyOfFeature();

        Effect pick = model.update(Command.CHANGE_SCOPE);

        Effect.LoadGitHubBranches branches = find(pick, Effect.LoadGitHubBranches.class);
        Effect.LoadTags tags = find(pick, Effect.LoadTags.class);
        assertEquals(branches.requestId(), tags.requestId());
        assertTrue(tags.checkout().isEmpty(), "GitHub's tags, as GitHub compares them, even in a clone");
        RepoPopup.GitHubBranches picker = assertInstanceOf(RepoPopup.GitHubBranches.class, popup(model));
        assertEquals(Optional.of(new RepoPopup.Comparing(true, "feat/picker", Optional.empty())), picker.comparing());
        assertTrue(model.state().filtering(), "letters go to the filter");
        assertEquals(KeyMap.COMPARE_PICK_HINTS, AppView.hintsFor(model.state()));
    }

    @Test
    void theBaseStartsOnTheDefaultBranchAndTheTagsFollowTheBranches() {
        AppModel model = pickingBase();

        RepoPopup.GitHubBranches picker = (RepoPopup.GitHubBranches) popup(model);
        assertEquals(Optional.of("main"), picker.chosen());
        assertEquals(5, picker.rows());

        type(model, "v1.0");
        picker = (RepoPopup.GitHubBranches) popup(model);
        assertEquals(List.of(), picker.shown());
        assertEquals(Optional.of("v1.0.0"), picker.chosen());
    }

    @Test
    void enterComparesTheBaseChosenWithTheHistorysBranch() {
        AppModel model = pickingBase();
        type(model, "v1.1");

        Effect.LoadCompare load = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));

        assertEquals("v1.1.0", load.base());
        assertEquals("feat/picker", load.head());
        RepoPopup.Compare compare = assertInstanceOf(RepoPopup.Compare.class, popup(model));
        assertTrue(compare.readOnly());

        model.onComparison(load.requestId(), comparison(commits(0, 2), 2));
        compare = (RepoPopup.Compare) popup(model);
        assertEquals(commits(0, 2), compare.read());
        assertEquals(KeyMap.withCopyLink(KeyMap.COMPARE_HINTS), AppView.hintsFor(model.state()));
    }

    @Test
    void aTypedNameNoRefReadHasIsComparedAsItIs() {
        AppModel model = pickingBase();
        type(model, "release/2.x");

        Effect.LoadCompare load = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));

        assertEquals("release/2.x", load.base());
    }

    @Test
    void anAnswerForAnotherComparisonIsDropped() {
        AppModel model = pickingBase();
        Effect.LoadCompare first = (Effect.LoadCompare) model.update(Command.OPEN);
        model.update(Command.SYNC_FORK);

        model.onComparison(first.requestId(), comparison(commits(0, 2), 2));

        assertTrue(((RepoPopup.Compare) popup(model)).comparison().isEmpty());
    }

    @Test
    void vShowsTheFilesOfTheWholeComparisonWithoutAskingGitHub() {
        AppModel model = compared(2, 2);

        assertEquals(Effect.NONE, model.update(Command.VIEW_DIFF));

        PullPopup.Diff diff =
                ((RepoPopup.Compare) popup(model)).commits().diff().orElseThrow();
        assertEquals(Optional.of(List.of(FILE)), diff.files());
        assertTrue(diff.commit().isEmpty());
        Effect.OpenUrl url = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals("https://github.com/octocat/gh-luna/compare/main...feat/picker", url.url());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(((RepoPopup.Compare) popup(model)).commits().diff().isEmpty());
    }

    @Test
    void enterShowsTheDiffOfTheCommitUnderTheCursor() {
        AppModel model = compared(2, 2);
        model.update(Command.MOVE_DOWN);

        Effect.LoadCommitDiff load = Effects.find(model.update(Command.OPEN), Effect.LoadCommitDiff.class);
        assertEquals(commit(1).sha(), load.sha());
        model.onDiff(load.requestId(), List.of(FILE));

        assertEquals(
                Optional.of(List.of(FILE)),
                ((RepoPopup.Compare) popup(model)).commits().diff().flatMap(PullPopup.Diff::files));
        assertEquals(
                KeyMap.withCopyLink(KeyMap.withFind(KeyMap.diffHints(
                        KeyMap.COMMIT_DIFF_HINTS,
                        ((RepoPopup.Compare) popup(model)).commits().diff(),
                        false))),
                AppView.hintsFor(model.state()));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("c", "comment")));
    }

    @Test
    void sSwapsTheBaseAndTheHead() {
        AppModel model = compared(2, 2);

        Effect.LoadCompare swapped = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.SYNC_FORK));

        assertEquals("feat/picker", swapped.base());
        assertEquals("main", swapped.head());
    }

    @Test
    void bPicksTheHeadAgainAndEscGoesBackToTheComparisonAsItWas() {
        AppModel model = compared(2, 2);
        model.update(Command.MOVE_DOWN);
        RepoPopup.Compare before = (RepoPopup.Compare) popup(model);

        Effect pick = model.update(Command.BRANCHES);
        model.onGitHubBranches(find(pick, Effect.LoadGitHubBranches.class).requestId(), BRANCHES);
        RepoPopup.GitHubBranches picker = (RepoPopup.GitHubBranches) popup(model);
        assertFalse(picker.comparing().orElseThrow().base());
        assertEquals(Optional.of("feat/picker"), picker.chosen(), "the cursor starts on the head compared");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before, popup(model));

        pick = model.update(Command.BRANCHES);
        model.onGitHubBranches(find(pick, Effect.LoadGitHubBranches.class).requestId(), BRANCHES);
        type(model, "fix/typo");
        Effect.LoadCompare load = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));
        assertEquals("main", load.base());
        assertEquals("fix/typo", load.head());
    }

    @Test
    void enterOnTheRefTheComparisonAlreadyHasComesBackWithoutAskingAgain() {
        AppModel model = compared(2, 2);
        RepoPopup.Compare before = (RepoPopup.Compare) popup(model);
        Effect pick = model.update(Command.CHANGE_SCOPE);
        model.onGitHubBranches(find(pick, Effect.LoadGitHubBranches.class).requestId(), BRANCHES);

        assertEquals(Effect.NONE, model.update(Command.OPEN));

        assertEquals(before, popup(model));
    }

    @Test
    void movingOntoTheOldestCommitReadAsksForTheOlderOnesFromTheSameComparison() {
        // GitHub sent the 250 newest of 260: the 10 older ones are the first page, oldest first
        AppModel model = pickingBase();
        var first = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));
        model.onComparison(first.requestId(), comparison(commits(0, 250), 260));

        Effect.LoadCompareCommits load = assertInstanceOf(Effect.LoadCompareCommits.class, model.update(Command.END));

        assertEquals("base0sha", load.baseSha());
        assertEquals(commit(0).sha(), load.headSha());
        assertEquals(1, load.page());
        assertTrue(((RepoPopup.Compare) popup(model)).reading().isPresent());

        // The page holds the 100 oldest: only the 10 older than the ones read are kept, newest first
        List<Commit> oldestFirst = commits(160, 100).reversed();
        var checks =
                assertInstanceOf(Effect.LoadCheckRollups.class, model.onCompareCommits(load.requestId(), oldestFirst));
        assertEquals(10, checks.shas().size());

        RepoPopup.Compare compare = (RepoPopup.Compare) popup(model);
        assertEquals(260, compare.read().size());
        assertEquals(commits(250, 10), compare.read().subList(250, 260));
        assertEquals(0, compare.unread());
        assertEquals(249, compare.commits().cursor(), "the cursor stays on its commit");
    }

    @Test
    void olderCommitsAreAskedFromTheNewestPageThatHoldsThem() {
        AppModel model = compared(250, 1000);

        Effect.LoadCompareCommits load = (Effect.LoadCompareCommits) model.update(Command.END);

        // 750 unread: indices 0 to 749, oldest first, the newest of them on page 8 (700 to 799)
        assertEquals(8, load.page());
        model.onCompareCommits(load.requestId(), commits(200, 100).reversed());
        RepoPopup.Compare compare = (RepoPopup.Compare) popup(model);
        assertEquals(commits(250, 50), compare.read().subList(250, 300));
        assertEquals(700, compare.unread());
    }

    @Test
    void exactlyOnePageOfOlderCommitsIsTheFirstPage() {
        AppModel model = compared(250, 350);

        Effect.LoadCompareCommits load = (Effect.LoadCompareCommits) model.update(Command.END);

        assertEquals(1, load.page());
        model.onCompareCommits(load.requestId(), commits(250, 100).reversed());
        assertEquals(0, ((RepoPopup.Compare) popup(model)).unread());
    }

    @Test
    void escGoesBackStepByStepToTheOverview() {
        AppModel model = compared(2, 2);
        model.update(Command.VIEW_DIFF);
        assertEquals(KeyMap.withCopyLink(KeyMap.withFind(KeyMap.COMMIT_DIFF_HINTS)), AppView.hintsFor(model.state()));

        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(RepoPopup.Compare.class, popup(model));
        assertEquals(KeyMap.withCopyLink(KeyMap.COMPARE_HINTS), AppView.hintsFor(model.state()));

        model.update(Command.CLOSE_OVERLAY);
        RepoPopup.History history = assertInstanceOf(RepoPopup.History.class, popup(model));
        assertEquals("feat/picker", history.branch());
        assertEquals(KeyMap.withCopyLink(KeyMap.withCloneTab(KeyMap.HISTORY_HINTS)), AppView.hintsFor(model.state()));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void escInTheBasePickerClearsTheFilterThenGoesBackToTheHistory() {
        AppModel model = pickingBase();
        type(model, "v1");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", ((RepoPopup.GitHubBranches) popup(model)).filter());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                "feat/picker",
                assertInstanceOf(RepoPopup.History.class, popup(model)).branch());
    }

    @Test
    void theBranchPickerOfTheHistoryStillListsBranchesOnly() {
        AppModel model = historyOfFeature();

        assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.BRANCHES));

        assertTrue(((RepoPopup.GitHubBranches) popup(model)).comparing().isEmpty());
    }

    @Test
    void picking80x24() throws IOException {
        ScreensGoldenTest.assertGolden("compare-pick-80x24.txt", pickingBase(), 80, 24);
    }

    @Test
    void compare80x24() throws IOException {
        AppModel model = compared(3, 263);
        model.onCheckRollups(
                ((RepoPopup.Compare) popup(model)).commits().rollups().requestId(),
                Map.of(commit(0).sha(), new CheckRollup(CheckRollup.State.SUCCESS, 3, 3)));
        ScreensGoldenTest.assertGolden("compare-80x24.txt", model, 80, 24);
    }

    @Test
    void compare60x16() throws IOException {
        ScreensGoldenTest.assertGolden("compare-60x16.txt", compared(3, 3), 60, 16);
    }

    @Test
    void compareFiles80x24() throws IOException {
        AppModel model = compared(3, 3);
        model.update(Command.VIEW_DIFF);
        ScreensGoldenTest.assertGolden("compare-files-80x24.txt", model, 80, 24);
    }
}

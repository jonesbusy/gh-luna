package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Style;
import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.Comparison;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The checks of each commit in the lists read from GitHub: a pull request's commits, the history and a comparison. Each
 * page of commits shows at once and asks for its checks, which fill the column when GitHub answers.
 */
class CommitListChecksTest {

    private static final CheckRollup PASSED = new CheckRollup(CheckRollup.State.SUCCESS, 4, 4);
    private static final CheckRollup FAILED = new CheckRollup(CheckRollup.State.FAILURE, 3, 4);
    private static final CheckRollup RUNNING = new CheckRollup(CheckRollup.State.PENDING, 1, 3);

    private static Commit commit(int index) {
        return new Commit(
                "%07d".formatted(index) + "abcdef0123456789",
                "Change number " + index,
                "alice",
                TestClock.NOW.minus(Duration.ofHours(index)));
    }

    private static List<Commit> commits(int from, int count) {
        return IntStream.range(from, from + count)
                .mapToObj(CommitListChecksTest::commit)
                .toList();
    }

    private static List<String> shas(List<Commit> commits) {
        return commits.stream().map(Commit::sha).toList();
    }

    private static RepoPopup popup(AppModel model) {
        return model.state().open().work().popup().orElseThrow();
    }

    private static PullPopup.Commits history(AppModel model) {
        return assertInstanceOf(RepoPopup.History.class, popup(model)).commits();
    }

    /** The read of the checks a page asks, beside the one of the tags. */
    private static Effect.LoadCheckRollups checks(Effect effect) {
        return Effects.find(effect, Effect.LoadCheckRollups.class);
    }

    /** A clone's history open, its first page not answered yet. */
    private static AppModel openingHistory(List<Effect.LoadHistory> loads) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        loads.add(assertInstanceOf(Effect.LoadHistory.class, model.update(Command.HISTORY)));
        return model;
    }

    private static String plain(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.RGB, "1.2.3", TestClock.FIXED).render(model.state(), width, height), width, height));
    }

    /** The style of the cell at {@code offset} in the first place {@code text} shows on screen. */
    private static Style styleAt(Buffer buffer, String text, int offset) {
        for (int y = 0; y < buffer.height(); y++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < buffer.width(); x++) {
                row.append(buffer.get(x, y).symbol());
            }
            int at = row.indexOf(text);
            if (at >= 0) {
                return buffer.get(at + offset, y).style();
            }
        }
        throw new AssertionError("Not on screen: " + text + "\n" + Frames.toPlainText(buffer));
    }

    @Test
    void aPageOfTheHistoryShowsAtOnceThenAsksForItsChecksUnderItsOwnId() {
        List<Effect.LoadHistory> loads = new ArrayList<>();
        AppModel model = openingHistory(loads);

        Effect.LoadCheckRollups read =
                checks(model.onHistory(loads.getFirst().requestId(), new CommitClient.CommitPage(commits(0, 3), true)));

        assertEquals(3, history(model).commits().orElseThrow().size(), "the commits show before their checks");
        assertEquals(shas(commits(0, 3)), read.shas());
        assertEquals(PullFixtures.GH_LUNA, read.repo());
        assertNotEquals(loads.getFirst().requestId(), read.requestId(), "a read of its own kind has its own id");
        assertEquals(history(model).rollups().requestId(), read.requestId());
    }

    @Test
    void theChecksFillTheColumnWhenGitHubAnswers() {
        List<Effect.LoadHistory> loads = new ArrayList<>();
        AppModel model = openingHistory(loads);
        Effect.LoadCheckRollups read = checks(
                model.onHistory(loads.getFirst().requestId(), new CommitClient.CommitPage(commits(0, 3), false)));
        assertFalse(plain(model, 80, 24).contains("4/4"), "no column before the answer");

        model.onCheckRollups(
                read.requestId(),
                Map.of(
                        commit(0).sha(),
                        PASSED,
                        commit(1).sha(),
                        FAILED,
                        commit(2).sha(),
                        CheckRollup.NONE));

        String screen = plain(model, 80, 24);
        assertTrue(screen.contains("0000000  ✓ 4/4  Change number 0"), screen);
        assertTrue(screen.contains("0000001  ✗ 3/4  Change number 1"), screen);
        assertTrue(screen.contains("0000002         Change number 2"), "a commit with no check shows nothing");
    }

    @Test
    void theColumnShowsOnlyWhenSomeCommitHasChecks() {
        List<Effect.LoadHistory> loads = new ArrayList<>();
        AppModel model = openingHistory(loads);
        Effect.LoadCheckRollups read = checks(
                model.onHistory(loads.getFirst().requestId(), new CommitClient.CommitPage(commits(0, 2), false)));
        String before = plain(model, 80, 24);

        model.onCheckRollups(
                read.requestId(),
                Map.of(commit(0).sha(), CheckRollup.NONE, commit(1).sha(), CheckRollup.NONE));

        assertEquals(before, plain(model, 80, 24));
    }

    @Test
    void anAnswerForAnotherListIsDropped() {
        List<Effect.LoadHistory> loads = new ArrayList<>();
        AppModel model = openingHistory(loads);
        Effect.LoadCheckRollups read = checks(
                model.onHistory(loads.getFirst().requestId(), new CommitClient.CommitPage(commits(0, 2), false)));

        model.onCheckRollups(read.requestId() + 1000, Map.of(commit(0).sha(), PASSED));

        assertTrue(history(model).rollups().read().isEmpty());
    }

    @Test
    void everyNewPageAsksForTheChecksOfItsOwnCommitsOnly() {
        List<Effect.LoadHistory> loads = new ArrayList<>();
        AppModel model = openingHistory(loads);
        Effect.LoadCheckRollups first =
                checks(model.onHistory(loads.getFirst().requestId(), new CommitClient.CommitPage(commits(0, 2), true)));
        model.onCheckRollups(
                first.requestId(), Map.of(commit(0).sha(), PASSED, commit(1).sha(), FAILED));
        Effect.LoadHistory next = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.MOVE_DOWN));

        Effect.LoadCheckRollups second =
                checks(model.onHistory(next.requestId(), new CommitClient.CommitPage(commits(2, 2), false)));

        assertEquals(shas(commits(2, 2)), second.shas());
        assertEquals(first.requestId(), second.requestId(), "the same list, so the same id");
        model.onCheckRollups(second.requestId(), Map.of(commit(2).sha(), RUNNING));
        assertEquals(PASSED, history(model).rollups().read().get(commit(0).sha()), "the first page keeps its own");
        String screen = plain(model, 80, 24);
        assertTrue(screen.contains("0000002  ⋯ 1/3  Change number 2"), "checks still running: " + screen);
    }

    @Test
    void withoutAnAnswerTheListHasNoColumnAndStillOpensACommit() {
        List<Effect.LoadHistory> loads = new ArrayList<>();
        AppModel model = openingHistory(loads);
        model.onHistory(loads.getFirst().requestId(), new CommitClient.CommitPage(commits(0, 2), false));

        // GhLunaApp reports no answer when the read fails
        assertInstanceOf(
                Effect.LoadCommitDiff.class, Effects.find(model.update(Command.OPEN), Effect.LoadCommitDiff.class));
        assertTrue(history(model).rollups().read().isEmpty());
    }

    @Test
    void checksThatAnsweredWhileTheHistoryWasHiddenAreAskedAgainWhenItShows() {
        List<Effect.LoadHistory> loads = new ArrayList<>();
        AppModel model = openingHistory(loads);
        Effect page = model.onHistory(loads.getFirst().requestId(), new CommitClient.CommitPage(commits(0, 2), false));
        Effect.LoadCheckRollups read = checks(page);
        model.onHistoryTags(
                Effects.find(page, Effect.LoadHistoryTags.class).requestId(),
                new BranchClient.TagPage(List.of(), Optional.empty()));
        Effect.LoadGitHubBranches branches =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.BRANCHES));
        model.onGitHubBranches(
                branches.requestId(),
                new BranchClient.BranchPage(List.of(new Branch("main", Optional.empty())), false));
        model.onCheckRollups(
                read.requestId(), Map.of(commit(0).sha(), PASSED, commit(1).sha(), PASSED));

        Effect.LoadCheckRollups again = checks(model.update(Command.CLOSE_OVERLAY));

        assertEquals(read, again);
        model.onCheckRollups(
                again.requestId(), Map.of(commit(0).sha(), PASSED, commit(1).sha(), PASSED));
        assertEquals(Effect.NONE, closeAndReopenBranches(model), "nothing more to ask once they answered");
    }

    private static Effect closeAndReopenBranches(AppModel model) {
        Effect.LoadGitHubBranches branches =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.BRANCHES));
        model.onGitHubBranches(
                branches.requestId(),
                new BranchClient.BranchPage(List.of(new Branch("main", Optional.empty())), false));
        return model.update(Command.CLOSE_OVERLAY);
    }

    @Test
    void aPullRequestsCommitsAskForTheirChecksOnceRead() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.VIEW_DIFF);
        Effect.LoadCommits load = Effects.find(model.update(Command.NEXT_TAB), Effect.LoadCommits.class);

        Effect.LoadCheckRollups read =
                assertInstanceOf(Effect.LoadCheckRollups.class, model.onCommits(load.requestId(), commits(0, 2)));
        assertEquals(shas(commits(0, 2)), read.shas());
        model.onCheckRollups(read.requestId(), Map.of(commit(0).sha(), FAILED));

        String screen = plain(model, 80, 24);
        assertTrue(screen.contains("0000000  ✗ 3/4  Change number 0"), screen);
    }

    @Test
    void aComparisonAndItsOlderCommitsAskForTheirChecks() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory main = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(main.requestId(), new CommitClient.CommitPage(commits(0, 3), false));
        Effect pick = model.update(Command.CHANGE_SCOPE);
        model.onGitHubBranches(
                Effects.find(pick, Effect.LoadGitHubBranches.class).requestId(),
                new BranchClient.BranchPage(
                        List.of(new Branch("main", Optional.empty()), new Branch("feat", Optional.empty())), false));
        Effect.LoadCompare load = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));

        Effect.LoadCheckRollups read = assertInstanceOf(
                Effect.LoadCheckRollups.class,
                model.onComparison(
                        load.requestId(),
                        new Comparison(Comparison.Status.AHEAD, 3, 0, 3, "base0sha", commits(1, 2), List.of())));
        assertEquals(shas(commits(1, 2)), read.shas());

        RepoPopup.Compare compare = assertInstanceOf(RepoPopup.Compare.class, popup(model));
        assertEquals(compare.commits().rollups().requestId(), read.requestId());
        Effect.LoadCompareCommits older =
                assertInstanceOf(Effect.LoadCompareCommits.class, model.update(Command.MOVE_DOWN));
        Effect.LoadCheckRollups olderRead = assertInstanceOf(
                Effect.LoadCheckRollups.class, model.onCompareCommits(older.requestId(), List.of(commit(3))));
        assertEquals(List.of(commit(3).sha()), olderRead.shas());
        assertEquals(read.requestId(), olderRead.requestId());

        model.onCheckRollups(read.requestId(), Map.of(commit(1).sha(), PASSED));
        assertTrue(plain(model, 80, 24).contains("0000001  ✓ 4/4  Change number 1"), plain(model, 80, 24));
    }

    @Test
    void theMarkTakesTheColourOfItsStateAndTheCountKeepsIt() {
        List<Effect.LoadHistory> loads = new ArrayList<>();
        AppModel model = openingHistory(loads);
        Effect.LoadCheckRollups read = checks(
                model.onHistory(loads.getFirst().requestId(), new CommitClient.CommitPage(commits(0, 3), false)));
        model.onCheckRollups(
                read.requestId(),
                Map.of(
                        commit(0).sha(),
                        PASSED,
                        commit(1).sha(),
                        FAILED,
                        commit(2).sha(),
                        RUNNING));
        Theme theme = Theme.RGB;
        Buffer buffer =
                Frames.render(new AppView(theme, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24);

        assertEquals(Optional.of(theme.success()), styleAt(buffer, "✓ 4/4", 0).fg());
        assertEquals(Optional.of(theme.success()), styleAt(buffer, "✓ 4/4", 2).fg());
        assertEquals(Optional.of(theme.error()), styleAt(buffer, "✗ 3/4", 0).fg());
        assertEquals(Optional.of(theme.warning()), styleAt(buffer, "⋯ 1/3", 0).fg());
        assertNotEquals(
                Optional.of(theme.success()),
                styleAt(buffer, "Change number 0", 0).fg(),
                "the headline stays");
    }
}

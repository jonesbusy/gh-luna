package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.git.GitLog.Kind;
import io.github.jonesbusy.ghluna.git.GitLog.Ref;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.Signature;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The commits of a clone, every branch and tag together: the other side of the history, on Tab. */
class CloneGraphTest {

    private static final Ref MAIN = new Ref(Kind.LOCAL, "main", true);
    private static final Ref FEAT = new Ref(Kind.LOCAL, "feat/graph", false);
    private static final Ref ORIGIN = new Ref(Kind.REMOTE, "origin/main", false);
    private static final Ref TAG = new Ref(Kind.TAG, "v1.0.0", false);

    private static final List<Commit> COMMITS =
            CommitGraphTest.commits("f2: f1", "m1: b2 x1", "x1: a1", "f1: b2", "b2: a1", "a1: a0", "a0:");

    private static final Map<String, List<Ref>> NAMES =
            Map.of("f2", List.of(FEAT), "m1", List.of(MAIN, ORIGIN), "a1", List.of(TAG));

    private static GitLog page(List<Commit> commits, boolean more, Set<String> cut) {
        return new GitLog(commits, NAMES, more, cut, List.of(FEAT, MAIN, ORIGIN, TAG));
    }

    private static RepoPopup.CloneGraph graph(AppModel model) {
        return assertInstanceOf(
                RepoPopup.CloneGraph.class, model.state().open().work().popup().orElseThrow());
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(c -> model.update(new Action.Type(c)));
    }

    /** L, then Tab: GitHub's history is read, then the clone's. */
    private static AppModel opened(GitLog page) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory history = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(history.requestId(), new CommitClient.CommitPage(CommitGraphTest.commits("a0:"), false));
        Effect.LoadCloneGraph load = assertInstanceOf(Effect.LoadCloneGraph.class, model.update(Command.NEXT_TAB));
        assertEquals(CloneFixtures.CLONE, load.checkout());
        assertEquals(Optional.empty(), load.only());
        assertEquals(0, load.skip());
        model.onCloneGraph(load.requestId(), page);
        return model;
    }

    @Test
    void tabGoesFromGitHubsHistoryToTheClonesAndBackAsItWas() {
        AppModel model = opened(page(COMMITS, false, Set.of()));
        assertEquals(CommitGraph.of(COMMITS), graph(model).graph());

        // The history read before is shown, not read again: only the checks it lacks are asked
        assertInstanceOf(Effect.LoadCheckRollups.class, model.update(Command.NEXT_TAB));

        RepoPopup.History history = assertInstanceOf(
                RepoPopup.History.class, model.state().open().work().popup().orElseThrow());
        assertEquals(1, history.commits().commits().orElseThrow().size());
    }

    @Test
    void theHistoryStillBeingReadWhenTabLeavesItGetsItsPage() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory history = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.update(Command.NEXT_TAB);

        model.onHistory(history.requestId(), new CommitClient.CommitPage(COMMITS, false));
        assertInstanceOf(
                RepoPopup.CloneGraph.class, model.state().open().work().popup().orElseThrow());
        model.update(Command.PREVIOUS_TAB);

        RepoPopup.History shown = assertInstanceOf(
                RepoPopup.History.class, model.state().open().work().popup().orElseThrow());
        assertEquals(COMMITS, shown.commits().commits().orElseThrow());
    }

    @Test
    void offlineLOpensTheCloneAndTabHasNoHistoryToGoTo() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), new RepoInfo.Unavailable("offline"));
        assertInstanceOf(Effect.LoadCloneGraph.class, model.update(Command.HISTORY));

        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));
        assertInstanceOf(
                RepoPopup.CloneGraph.class, model.state().open().work().popup().orElseThrow());
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "GitHub")));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void theLastCommitReadsTheNextPageOnceAndACommitIsListedOnce() {
        AppModel model = opened(page(COMMITS.subList(0, 4), true, Set.of()));

        Effect.LoadCloneGraph next = assertInstanceOf(Effect.LoadCloneGraph.class, model.update(Command.END));
        assertEquals(GitLog.PAGE, next.skip());
        assertEquals(Effect.NONE, model.update(Command.END));
        model.onCloneGraph(next.requestId(), page(COMMITS.subList(3, 7), false, Set.of()));

        assertEquals(COMMITS, graph(model).commits().commits().orElseThrow());
        assertEquals(CommitGraph.of(COMMITS), graph(model).graph());
    }

    @Test
    void enterReadsTheDiffFromTheCloneAndEscGoesBackToTheCommits() {
        AppModel model = opened(page(COMMITS, false, Set.of()));
        model.update(Command.MOVE_DOWN);

        Effect.LoadLocalCommitDiff load =
                assertInstanceOf(Effect.LoadLocalCommitDiff.class, model.update(Command.OPEN));
        assertEquals("m1", load.sha());
        model.onDiff(load.requestId(), List.of());
        assertTrue(graph(model).commits().diff().orElseThrow().files().isPresent());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(graph(model).commits().diff().isEmpty());
        assertEquals(1, graph(model).commits().cursor());
    }

    @Test
    void bPicksOneBranchByTypingAndEscClearsThenCloses() {
        AppModel model = opened(page(COMMITS, false, Set.of()));
        model.update(Command.BRANCHES);
        assertTrue(model.state().filtering());
        assertEquals(
                List.of(Optional.empty(), Optional.of(MAIN), Optional.of(FEAT), Optional.of(ORIGIN), Optional.of(TAG)),
                graph(model).choices());

        type(model, "v1");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", graph(model).picking().orElseThrow().filter());
        type(model, "GRAPH");
        Effect.LoadCloneGraph load = assertInstanceOf(Effect.LoadCloneGraph.class, model.update(Command.OPEN));

        assertEquals(Optional.of(FEAT), load.only());
        assertEquals("refs/heads/feat/graph", load.only().orElseThrow().fullName());
        assertTrue(graph(model).picking().isEmpty());
        assertFalse(model.state().filtering());
    }

    @Test
    void aFailureIsShownAndALateAnswerIsIgnored() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), new RepoInfo.Unavailable("offline"));
        Effect.LoadCloneGraph first = (Effect.LoadCloneGraph) model.update(Command.HISTORY);
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadCloneGraph second = (Effect.LoadCloneGraph) model.update(Command.HISTORY);

        model.onCloneGraph(first.requestId(), page(COMMITS, false, Set.of()));
        assertTrue(graph(model).commits().commits().isEmpty());
        model.onCloneGraphFailure(second.requestId(), "not a repository");
        assertEquals(Optional.of("not a repository"), graph(model).commits().failure());
    }

    @Test
    void localSignatures() throws IOException {
        List<Commit> commits = List.of(
                new Commit("f2", "Unsigned", "alice", TestClock.NOW, Optional.of(Signature.LOCAL_UNSIGNED)),
                new Commit("f1", "Signed", "alice", TestClock.NOW, Optional.of(Signature.LOCAL_SIGNED)),
                new Commit("b2", "Unknown", "alice", TestClock.NOW, Optional.of(Signature.UNAVAILABLE)),
                COMMITS.get(1));
        ScreensGoldenTest.assertGolden("clone-signatures-80x24.txt", opened(page(commits, false, Set.of())), 80, 24);
    }

    @Test
    void frames() throws IOException {
        AppModel model = opened(page(COMMITS, false, Set.of("a0")));
        ScreensGoldenTest.assertGolden("clone-graph-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("clone-graph-60x16.txt", model, 60, 16);
        model.update(Command.BRANCHES);
        ScreensGoldenTest.assertGolden("clone-graph-pick-80x24.txt", model, 80, 24);
    }
}

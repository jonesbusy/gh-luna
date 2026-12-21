package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Blame;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Who last changed each line of a file in the viewer, of a clone or of a branch on GitHub, and its commit. */
class BlameTest {

    private static final String TREE_COMMIT = "0123456789abcdef0123456789abcdef01234567";
    private static final Commit FIRST =
            new Commit("a".repeat(40), "Start the project", "alice", Instant.parse("2026-01-10T10:00:00Z"));
    private static final Commit SECOND =
            new Commit("b".repeat(40), "Read the token from gh", "bob", Instant.parse("2026-12-12T10:00:00Z"));
    private static final Commit NOT_COMMITTED = new Commit("0".repeat(40), "", "", Instant.EPOCH);

    private static final String TEXT = """
            package app;

            class App {
                String token() {
                    return System.getenv("GH_TOKEN");
                }
            }
            """;

    private static final Blame BLAME = new Blame(
            List.of(new Blame.Range(1, 3, FIRST), new Blame.Range(4, 6, SECOND), new Blame.Range(7, 7, FIRST)));

    private static RepoPopup.File file(AppModel model) {
        return (RepoPopup.File) model.state().open().work().popup().orElseThrow();
    }

    private static RepoPopup.Blaming blaming(AppModel model) {
        return file(model).blaming().orElseThrow();
    }

    /** src/App.java of a repository that is not cloned, open in the viewer. */
    private static AppModel onGitHub() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoInfo(id, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(id, new Items.Ready(List.of()));
        model.onRepoDone(id);
        model.onWorkDone(id);
        long files = model.state().open().work().remote().requestId();
        model.onRemoteTree(files, new ContentClient.Tree(TREE_COMMIT, List.of("App.java"), false));
        model.onReadme(files, Optional.empty());
        Effect.ReadRemoteFile read = (Effect.ReadRemoteFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), TEXT);
        return model;
    }

    /** src/App.java of the clone, open in the viewer. */
    private static AppModel inAClone() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.OPEN);
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        model.onFile(read.requestId(), TEXT);
        return model;
    }

    private static AppModel blamed(AppModel model, Blame blame) {
        Effect.LoadBlame load = (Effect.LoadBlame) model.update(Command.BRANCHES);
        model.onBlame(load.requestId(), blame);
        return model;
    }

    @Test
    void bOnAFileFromGitHubAsksForItsBlameAtTheCommitOfTheTree() {
        AppModel model = onGitHub();

        Effect.LoadBlame load = assertInstanceOf(Effect.LoadBlame.class, model.update(Command.BRANCHES));

        assertEquals(Optional.of(TREE_COMMIT), load.commit());
        assertEquals("App.java", load.path());
        assertEquals(Optional.empty(), blaming(model).blame());
    }

    @Test
    void bOnAFileOfTheCloneAsksGitForTheBlame() {
        AppModel model = inAClone();

        Effect.LoadBlame load = assertInstanceOf(Effect.LoadBlame.class, model.update(Command.BRANCHES));

        assertEquals(Optional.of(CloneFixtures.CLONE), load.checkout());
        assertEquals(Optional.empty(), load.commit());
        assertEquals("src/App.java", load.path());
    }

    @Test
    void theArrowsMoveTheCursorAlongTheLines() {
        AppModel model = blamed(onGitHub(), BLAME);

        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);

        assertEquals(3, blaming(model).cursor());
        assertEquals(Optional.of(SECOND), blaming(model).chosen().map(Blame.Range::commit));
        model.update(Command.END);
        assertEquals(6, blaming(model).cursor());
    }

    @Test
    void enterShowsTheCommitOfTheLineFromGitHubAndEscGoesBackToTheBlame() {
        AppModel model = blamed(onGitHub(), BLAME);
        model.update(Command.PAGE_DOWN);
        model.update(Command.HOME);
        for (int line = 0; line < 4; line++) {
            model.update(Command.MOVE_DOWN);
        }

        Effect.LoadCommitDiff load = Effects.find(model.update(Command.OPEN), Effect.LoadCommitDiff.class);

        assertEquals(SECOND.sha(), load.sha());
        model.onDiff(load.requestId(), List.of());
        assertTrue(blaming(model).diff().orElseThrow().files().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(blaming(model).diff().isEmpty());
        assertEquals(4, blaming(model).cursor());
    }

    @Test
    void inACloneTheCommitIsReadWithGitSoACommitNotPushedShowsToo() {
        AppModel model = blamed(inAClone(), BLAME);

        Effect.LoadLocalCommitDiff load =
                assertInstanceOf(Effect.LoadLocalCommitDiff.class, model.update(Command.OPEN));

        assertEquals(CloneFixtures.CLONE, load.checkout());
        assertEquals(FIRST.sha(), load.sha());
    }

    @Test
    void aLineNotCommittedYetHasNoCommitToShow() {
        AppModel model = blamed(inAClone(), new Blame(List.of(new Blame.Range(1, 7, NOT_COMMITTED))));

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Effect.NONE, model.update(Command.OPEN_BROWSER));
    }

    @Test
    void oOpensTheCommitOfTheLineOnGitHub() {
        AppModel model = blamed(onGitHub(), BLAME);

        Effect.OpenUrl url = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));

        assertEquals("https://github.com/octocat/gh-luna/commit/" + FIRST.sha(), url.url());
    }

    @Test
    void bOrEscGoesBackToThePlainFile() {
        AppModel model = blamed(onGitHub(), BLAME);
        model.update(Command.BRANCHES);
        assertTrue(file(model).blaming().isEmpty());

        blamed(model, BLAME);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(file(model).blaming().isEmpty());
        assertTrue(model.state().open().work().popup().isPresent(), "the file stays open");
    }

    @Test
    void anAnswerForAnotherBlameIsDroppedAndAFailureIsShown() {
        AppModel model = onGitHub();
        Effect.LoadBlame first = (Effect.LoadBlame) model.update(Command.BRANCHES);
        model.update(Command.BRANCHES);
        Effect.LoadBlame second = (Effect.LoadBlame) model.update(Command.BRANCHES);

        model.onBlame(first.requestId(), BLAME);
        assertTrue(blaming(model).blame().isEmpty());

        model.onBlameFailure(second.requestId(), "fatal: no such path 'App.java' in HEAD");
        assertEquals(
                Optional.of("fatal: no such path 'App.java' in HEAD"),
                blaming(model).failure());
    }

    @Test
    void theDiffOfALocalCommitComesBackThroughOnDiff() {
        AppModel model = blamed(inAClone(), BLAME);
        Effect.LoadLocalCommitDiff load = (Effect.LoadLocalCommitDiff) model.update(Command.OPEN);

        model.onDiff(load.requestId(), List.of(new FileDiff("src/App.java", "", "modified", 1, 0, Optional.of("+x"))));

        assertEquals(
                1, blaming(model).diff().orElseThrow().files().orElseThrow().size());
    }

    @Test
    void blame80x24() throws IOException {
        AppModel model = blamed(onGitHub(), BLAME);
        for (int line = 0; line < 4; line++) {
            model.update(Command.MOVE_DOWN);
        }
        ScreensGoldenTest.assertGolden("blame-80x24.txt", model, 80, 24);
    }

    @Test
    void blameNotCommitted80x24() throws IOException {
        AppModel model = blamed(
                inAClone(), new Blame(List.of(new Blame.Range(1, 5, FIRST), new Blame.Range(6, 7, NOT_COMMITTED))));
        ScreensGoldenTest.assertGolden("blame-clone-80x24.txt", model, 80, 24);
    }

    @Test
    void blameReading60x16() throws IOException {
        AppModel model = onGitHub();
        model.update(Command.BRANCHES);
        ScreensGoldenTest.assertGolden("blame-reading-60x16.txt", model, 60, 16);
    }

    @Test
    void blameCommit80x24() throws IOException {
        AppModel model = blamed(onGitHub(), BLAME);
        Effect.LoadCommitDiff load = Effects.find(model.update(Command.OPEN), Effect.LoadCommitDiff.class);
        model.onDiff(
                load.requestId(),
                List.of(new FileDiff(
                        "App.java",
                        "",
                        "added",
                        7,
                        0,
                        Optional.of("@@ -0,0 +1,3 @@\n+package app;\n+\n+class App {"))));
        ScreensGoldenTest.assertGolden("blame-commit-80x24.txt", model, 80, 24);
    }
}

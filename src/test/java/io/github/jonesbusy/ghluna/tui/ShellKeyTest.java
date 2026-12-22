package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * $ opens the user's shell in the clone, from the overview or from a pull request checked out in it. Back from it, the
 * clone is read again, as after the editor.
 */
class ShellKeyTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final Remote ORIGIN = new Remote("origin", "git@github.com:octocat/gh-luna.git");

    private static final KeyMap.Hint SHELL = new KeyMap.Hint("$", "shell");

    private static GitStatus onFeature() {
        return new GitStatus("feature", Optional.of("origin/feature"), 0, 0, 0, 0).withRemotes(List.of(ORIGIN));
    }

    private static AppModel pull(GitStatus status, PullRequest pull) {
        AppModel model = CloneFixtures.insideAClone(status);
        model.update(Command.TAB_PULLS);
        long id = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(id, PullFixtures.detail(pull.withHeadRepo(Optional.of(PullFixtures.GH_LUNA))));
        return model;
    }

    private static Optional<String> pullNote(AppModel model) {
        return model.state().open().work().detail().orElseThrow().note().map(AppState.OpenRepo.Note::text);
    }

    @Test
    void onTheOverviewOfACloneItOpensTheShellThere() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertTrue(VIEW.hintsFor(model.state()).contains(SHELL));
        assertEquals(new Effect.OpenShell(CloneFixtures.CLONE), model.update(Command.SHELL));
    }

    @Test
    void notUnderTheHelp() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TOGGLE_HELP);
        assertEquals(Effect.NONE, model.update(Command.SHELL));
    }

    @Test
    void onAnotherTabItDoesNothing() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        assertEquals(Effect.NONE, model.update(Command.SHELL));
    }

    @Test
    void backFromTheShellTheCloneIsReadAgain() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.SHELL);
        Effect back = model.onShellExited(CloneFixtures.CLONE, Optional.empty());
        assertTrue(
                assertInstanceOf(Effect.Batch.class, back).effects().stream()
                        .anyMatch(Effect.LoadRepo.class::isInstance),
                "the clone is read again");
        assertTrue(model.state().open().progress().busy());
    }

    @Test
    void aShellThatCannotStartIsReported() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertEquals(
                Effect.NONE,
                model.onShellExited(CloneFixtures.CLONE, Optional.of("Cannot start /bin/nope: not found")));
        AppState.OpenRepo.Note note = model.state().open().note().orElseThrow();
        assertEquals("Cannot start /bin/nope: not found", note.text());
        assertFalse(note.ok());
    }

    @Test
    void anAnswerForAnotherCloneIsIgnored() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertEquals(Effect.NONE, model.onShellExited(Path.of("/elsewhere"), Optional.of("failed")));
        assertTrue(model.state().open().note().isEmpty());
    }

    @Test
    void onAPullRequestCheckedOutInTheCloneItOpensTheShellThere() {
        AppModel model = pull(onFeature(), PullFixtures.clean());
        assertTrue(VIEW.hintsFor(model.state()).contains(SHELL));
        assertEquals(new Effect.OpenShell(CloneFixtures.CLONE), model.update(Command.SHELL));

        assertInstanceOf(Effect.Batch.class, model.onShellExited(CloneFixtures.CLONE, Optional.empty()));
    }

    @Test
    void onAPullRequestNotCheckedOutTheNoteSaysHowToCheckItOut() {
        AppModel model = pull(CloneFixtures.clean().withRemotes(List.of(ORIGIN)), PullFixtures.clean());
        assertFalse(VIEW.hintsFor(model.state()).contains(SHELL));
        assertEquals(Effect.NONE, model.update(Command.SHELL));
        assertEquals(Optional.of("#42 is not checked out in the clone: s checks it out"), pullNote(model));
    }

    @Test
    void aConflictOnAPullRequestCheckedOutPointsToTheShell() {
        PullRequest dirty = PullFixtures.pull(WorkItem.State.OPEN, false, Optional.of(false), "dirty", false);

        AppModel here = pull(onFeature(), dirty);
        here.update(Command.BRANCHES);
        assertEquals(
                Optional.of("#42 conflicts with main: resolve the conflicts first, press $ to open a shell here"),
                pullNote(here));

        AppModel elsewhere = pull(CloneFixtures.clean().withRemotes(List.of(ORIGIN)), dirty);
        elsewhere.update(Command.BRANCHES);
        assertEquals(Optional.of("#42 conflicts with main: resolve the conflicts first"), pullNote(elsewhere));
    }
}

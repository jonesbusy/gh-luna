package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.PullFixtures.clean;
import static io.github.jonesbusy.ghluna.tui.PullFixtures.comment;
import static io.github.jonesbusy.ghluna.tui.PullFixtures.withComments;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitRemote;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** An answer that comes back late never takes the screen, or the text, from what the user moved on to. */
class InputKeptTest {

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(point -> model.update(new Action.Type(point)));
    }

    @Test
    void aReferenceResolvedWhileACommentIsWrittenLeavesTheComment() {
        AppModel model = PullFixtures.openPull(
                withComments(clean(), List.of(comment("octocat", "See #7.", "2026-12-01T10:00:00Z")), List.of()));
        Effect.ResolveReference resolve = assertInstanceOf(
                Effect.ResolveReference.class, ReferenceNavigationTest.openCommentLink(model, Command.NEXT_LINK));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CHANGE_SCOPE);
        type(model, "Thanks");

        assertEquals(Effect.NONE, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));

        PullPopup.Compose compose = assertInstanceOf(
                PullPopup.Compose.class, model.state().detailPopup().orElseThrow());
        assertEquals("Thanks", compose.edit().text());
    }

    @Test
    void aPasteIntoTheHelpFilterIsTyped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TOGGLE_HELP);
        model.update(Command.START_FILTER);

        model.update(new Action.Paste("pull\nrequest"));

        assertEquals("pull request", model.state().help().keyword());
    }

    @Test
    void escFromTheConfirmationOfARemoteGoesBackToWhatWasTyped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = (Effect.ReadClone) model.update(Command.REMOTES);
        model.onRemotes(read.requestId(), List.of(new GitRemote("origin", "url", Optional.empty(), false)));
        model.update(Command.APPROVE);
        type(model, "me");
        model.update(Command.COMPLETE);
        type(model, "https://github.com/me/gh-luna.git");
        model.update(Command.OPEN);
        assertFalse(model.state().filtering(), "the confirmation takes the keys");

        model.update(Command.CLOSE_OVERLAY);

        assertTrue(model.state().filtering(), "the keys are text again");
        RepoPopup.Remotes remotes =
                (RepoPopup.Remotes) model.state().repoPopup().orElseThrow();
        assertEquals(
                List.of("me", "https://github.com/me/gh-luna.git"),
                remotes.list().input().orElseThrow().values());
        model.update(Command.OPEN);
        Effect.ChangeClone change = assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));
        assertEquals(new CloneChange.AddRemote("me", "https://github.com/me/gh-luna.git"), change.change());
    }

    /** Deletes a branch from the picker, up to the call that runs. */
    private static Effect.Run deleting(AppModel model) {
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), List.of(GitBranch.local("done"), GitBranch.local("main")));
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(0));
        model.update(Command.OPEN);
        return (Effect.Run) model.update(Command.OPEN);
    }

    private static Effect deleted(AppModel model, Effect.Run run) {
        return model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.DELETE_BRANCH, true, "Deleted done locally.", Optional.empty()));
    }

    @Test
    void aBranchDeletionThatEndsWhileAFileIsLookedForLeavesTheFinder() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.Run run = deleting(model);
        model.update(Command.START_FILTER);
        type(model, "App");

        assertInstanceOf(Effect.LoadRepo.class, first(deleted(model, run)));

        RepoPopup.FindFile find = assertInstanceOf(
                RepoPopup.FindFile.class, model.state().repoPopup().orElseThrow());
        assertEquals("App", find.filter());
    }

    @Test
    void aBranchDeletionThatEndsOnAnotherTabDoesNotOpenThePickerThere() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.Run run = deleting(model);
        model.update(Command.TAB_PULLS);

        deleted(model, run);

        assertTrue(model.state().repoPopup().isEmpty());
    }

    private static Effect first(Effect effect) {
        return effect instanceof Effect.Batch batch ? first(batch.effects().getFirst()) : effect;
    }
}

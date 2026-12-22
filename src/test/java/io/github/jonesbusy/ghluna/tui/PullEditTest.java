package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * On a pull request, e edits the title, l the labels, and v shows the diff. An edit becomes a proposal that a second
 * Enter sends; Esc on the proposal goes back to the editor.
 */
class PullEditTest {

    private static AppModel open() {
        return PullFixtures.openPull(PullFixtures.detail(PullFixtures.labelled("bug", "ui")));
    }

    private static PullScreen pull(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static List<Effect> flatten(Effect effect) {
        List<Effect> all = new ArrayList<>();
        if (effect instanceof Effect.Batch batch) {
            batch.effects().forEach(inner -> all.addAll(flatten(inner)));
        } else {
            all.add(effect);
        }
        return all;
    }

    @Test
    void eOpensTheTitleEditorFilledWithTheTitle() {
        AppModel model = open();
        model.update(Command.EDIT_TITLE);
        PullPopup.Title title =
                assertInstanceOf(PullPopup.Title.class, pull(model).shownPopup().orElseThrow());
        assertEquals("Add the thing", title.text());
        assertTrue(model.state().editingText());
    }

    @Test
    void typingEditsTheTitleAtTheCursor() {
        AppModel model = open();
        model.update(Command.EDIT_TITLE);
        model.update(Command.HOME);
        type(model, "feat: ");
        model.update(Command.END);
        for (int i = 0; i < "thing".length(); i++) {
            model.update(Command.BACKSPACE);
        }
        type(model, "title");
        PullPopup.Title title = (PullPopup.Title) pull(model).shownPopup().orElseThrow();
        assertEquals("feat: Add the title", title.text());
        model.update(Command.FOLD);
        model.update(Command.DELETE);
        assertEquals(
                "feat: Add the titl",
                ((PullPopup.Title) pull(model).shownPopup().orElseThrow()).text());
    }

    @Test
    void enterProposesTheRenameAndASecondEnterSendsIt() {
        AppModel model = open();
        model.update(Command.EDIT_TITLE);
        type(model, " now");
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Optional.of(PullOperation.RENAME), pull(model).proposed());
        assertTrue(pull(model).shownPopup().isEmpty(), "the editor waits behind the confirm line");
        assertFalse(model.state().editingText());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.RENAME, run.operation());
        assertEquals(Optional.of(new PullChange.Title("Add the thing now")), run.change());
        assertTrue(pull(model).popup().isEmpty());
        assertEquals(Optional.of(PullOperation.RENAME), pull(model).running());
    }

    @Test
    void escOnTheProposalGoesBackToTheEditorAndEscAgainClosesIt() {
        AppModel model = open();
        model.update(Command.EDIT_TITLE);
        type(model, "!");
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(pull(model).proposed().isEmpty());
        assertEquals(
                "Add the thing!", ((PullPopup.Title) pull(model).shownPopup().orElseThrow()).text());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(pull(model).popup().isEmpty());
        assertTrue(model.state().open().work().pull().isPresent(), "the pull request stays open");
    }

    @Test
    void anUnchangedOrBlankTitleIsNotProposed() {
        AppModel model = open();
        model.update(Command.EDIT_TITLE);
        model.update(Command.OPEN);
        assertTrue(pull(model).proposed().isEmpty());
        assertTrue(pull(model).popup().isEmpty());
        assertEquals("The title is unchanged", pull(model).note().orElseThrow().text());

        model.update(Command.EDIT_TITLE);
        for (int i = 0; i < 20; i++) {
            model.update(Command.BACKSPACE);
        }
        type(model, "   ");
        model.update(Command.OPEN);
        assertTrue(pull(model).proposed().isEmpty());
        assertEquals(
                "A pull request needs a title", pull(model).note().orElseThrow().text());
    }

    @Test
    void lettersAreTitleTextNotCommands() {
        AppModel model = open();
        model.update(Command.EDIT_TITLE);
        type(model, "q");
        assertEquals(
                "Add the thingq", ((PullPopup.Title) pull(model).shownPopup().orElseThrow()).text());
    }

    @Test
    void theEditorsWaitForThePullRequest() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        assertTrue(pull(model).popup().isEmpty());
        assertEquals(
                "Still loading the pull request",
                pull(model).note().orElseThrow().text());
    }

    @Test
    void aRenameOfAMergedPullRequestIsAllowed() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.pull(
                io.github.jonesbusy.ghluna.github.WorkItem.State.MERGED, false, Optional.of(true), "clean", false)));
        model.update(Command.EDIT_TITLE);
        type(model, "!");
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.RENAME), pull(model).proposed());
    }

    @Test
    void lOpensTheLabelPickerAndAsksForTheRepositorysLabels() {
        AppModel model = open();
        Effect.LoadLabels load = assertInstanceOf(Effect.LoadLabels.class, model.update(Command.EDIT_LABELS));
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        PullPopup.Labels labels = assertInstanceOf(
                PullPopup.Labels.class, pull(model).shownPopup().orElseThrow());
        assertTrue(labels.available().isEmpty());
        assertEquals(java.util.Set.of("bug", "ui"), labels.chosen());
    }

    @Test
    void theLabelsArriveSortedWithThePullRequestsOwnAdded() {
        AppModel model = open();
        Effect.LoadLabels load = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("docs", "Bug", "bug"));
        PullPopup.Labels labels = (PullPopup.Labels) pull(model).shownPopup().orElseThrow();
        assertEquals(List.of("Bug", "bug", "docs", "ui"), labels.available().orElseThrow());
    }

    @Test
    void anOlderLabelAnswerIsDropped() {
        AppModel model = open();
        Effect.LoadLabels first = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.EDIT_LABELS);
        model.onLabels(first.requestId(), List.of("docs"));
        PullPopup.Labels labels = (PullPopup.Labels) pull(model).shownPopup().orElseThrow();
        assertTrue(labels.available().isEmpty());
    }

    @Test
    void spaceTicksAndEnterProposesOnlyTheChangedLabels() {
        AppModel model = open();
        Effect.LoadLabels load = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug", "docs", "ui"));
        // bug is first: untick it; then docs: tick it
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.RELABEL), pull(model).proposed());
        assertEquals(
                Optional.of(new PullChange.Labels(List.of("docs"), List.of("bug"))),
                pull(model).change());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.RELABEL, run.operation());
        assertEquals(Optional.of(new PullChange.Labels(List.of("docs"), List.of("bug"))), run.change());
    }

    @Test
    void untouchedLabelsAreNotProposed() {
        AppModel model = open();
        Effect.LoadLabels load = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug", "ui"));
        model.update(Command.MARK);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        assertTrue(pull(model).proposed().isEmpty());
        assertEquals(
                "The labels are unchanged", pull(model).note().orElseThrow().text());
    }

    @Test
    void aFailedLabelReadIsShownAndEnterCloses() {
        AppModel model = open();
        Effect.LoadLabels load = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabelsFailure(load.requestId(), "Not Found");
        PullPopup.Labels labels = (PullPopup.Labels) pull(model).shownPopup().orElseThrow();
        assertEquals(Optional.of("Cannot read the labels: Not Found"), labels.failure());
        model.update(Command.OPEN);
        assertTrue(pull(model).popup().isEmpty());
    }

    @Test
    void anotherProposalDropsTheWaitingEdit() {
        AppModel model = open();
        model.update(Command.EDIT_TITLE);
        type(model, "!");
        model.update(Command.OPEN);
        model.update(Command.APPROVE);
        assertEquals(Optional.of(PullOperation.APPROVE), pull(model).proposed());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(pull(model).popup().isEmpty(), "Esc does not bring back the dropped rename");
    }

    @Test
    void aDoneRenameReadsThePullRequestAndTheListsAgainAndKeepsItOnTheDashboard() {
        AppModel model = open();
        model.update(Command.EDIT_TITLE);
        type(model, "!");
        model.update(Command.OPEN);
        Effect.RunPull run = (Effect.RunPull) model.update(Command.OPEN);
        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.RENAME, 42, true, "Renamed #42"));
        List<Effect> effects = flatten(after);
        assertTrue(effects.stream().anyMatch(Effect.LoadWork.class::isInstance), effects.toString());
        Effect.LoadPull reload = effects.stream()
                .filter(Effect.LoadPull.class::isInstance)
                .map(Effect.LoadPull.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(java.util.Set.of(PullScreen.Part.HEAD, PullScreen.Part.EVENTS), reload.parts());
        assertEquals("Renamed #42", pull(model).note().orElseThrow().text());
        assertTrue(pull(model).running().isEmpty());
    }

    @Test
    void vOpensTheDiffAndAsksForTheFiles() {
        AppModel model = open();
        Effect.LoadDiff load = assertInstanceOf(Effect.LoadDiff.class, model.update(Command.VIEW_DIFF));
        assertEquals(42, load.number());
        PullPopup.Diff diff =
                assertInstanceOf(PullPopup.Diff.class, pull(model).shownPopup().orElseThrow());
        assertTrue(diff.files().isEmpty());
    }

    private static List<FileDiff> files() {
        String patch = String.join(
                "\n",
                java.util.stream.IntStream.rangeClosed(1, 40)
                        .mapToObj(index -> "+line " + index)
                        .toList());
        return List.of(
                new FileDiff("a.txt", "", "modified", 40, 0, Optional.of(patch)),
                new FileDiff("b.txt", "", "added", 40, 0, Optional.of(patch)));
    }

    @Test
    void theArrowsMoveACursorThatTheDiffScrollsToAndLeftAndRightJumpBetweenFiles() {
        AppModel model = open();
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), files());
        model.update(Command.MOVE_DOWN, 10, 80, 24);
        PullPopup.Diff diff = (PullPopup.Diff) pull(model).shownPopup().orElseThrow();
        assertEquals(1, diff.cursor());
        assertEquals(0, diff.scroll(), "the cursor is still in view");

        DiffText.Layout layout = DiffText.layout(files(), AppView.readerTextWidth(80));
        int visible = AppView.readerRows(24);
        model.update(Command.UNFOLD, 10, 80, 24);
        diff = (PullPopup.Diff) pull(model).shownPopup().orElseThrow();
        assertEquals(layout.fileStarts().get(0), diff.cursor());
        assertEquals(layout.fileStarts().get(0), diff.scroll(), "the file's header at the top");
        model.update(Command.UNFOLD, 10, 80, 24);
        diff = (PullPopup.Diff) pull(model).shownPopup().orElseThrow();
        assertEquals(layout.fileStarts().get(1), diff.cursor());
        model.update(Command.FOLD, 10, 80, 24);
        diff = (PullPopup.Diff) pull(model).shownPopup().orElseThrow();
        assertEquals(layout.fileStarts().get(0), diff.cursor());

        for (int step = 0; step < visible + 3; step++) {
            model.update(Command.MOVE_DOWN, 10, 80, 24);
        }
        diff = (PullPopup.Diff) pull(model).shownPopup().orElseThrow();
        assertEquals(layout.fileStarts().get(0) + visible + 3, diff.cursor());
        assertEquals(diff.cursor() - visible + 1, diff.scroll(), "the cursor stays on the last row in view");

        model.update(Command.END, 10, 80, 24);
        diff = (PullPopup.Diff) pull(model).shownPopup().orElseThrow();
        assertEquals(layout.rows().size() - 1, diff.cursor());
        assertEquals(layout.rows().size() - visible, diff.scroll());
        model.update(Command.HOME, 10, 80, 24);
        diff = (PullPopup.Diff) pull(model).shownPopup().orElseThrow();
        assertEquals(0, diff.cursor());
        assertEquals(0, diff.scroll());
    }

    @Test
    void oInTheDiffOpensTheFilesTabOnGitHub() {
        AppModel model = open();
        model.update(Command.VIEW_DIFF);
        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals("https://github.com/octocat/gh-luna/pull/42/files", open.url());
    }

    @Test
    void escClosesTheDiffAndKeepsThePullRequest() {
        AppModel model = open();
        model.update(Command.VIEW_DIFF);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(pull(model).popup().isEmpty());
        assertTrue(model.state().open().work().pull().isPresent());
    }

    @Test
    void anOlderDiffAnswerIsDropped() {
        AppModel model = open();
        Effect.LoadDiff first = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.VIEW_DIFF);
        model.onDiff(first.requestId(), files());
        assertTrue(((PullPopup.Diff) pull(model).shownPopup().orElseThrow())
                .files()
                .isEmpty());
    }

    @Test
    void thePopupsTakeTabSoItNeverLeavesThePullRequestUnderThem() {
        AppModel model = open();
        model.update(Command.VIEW_DIFF);
        model.update(Command.NEXT_TAB);
        assertTrue(model.state().open().work().pull().isPresent());
        assertTrue(pull(model).shownPopup().isPresent());
    }

    private static List<Commit> commits() {
        return List.of(
                new Commit("aaaaaaa111", "First", "alice", Instant.EPOCH),
                new Commit("bbbbbbb222", "Second", "bob", Instant.EPOCH));
    }

    @Test
    void tabInTheDiffShowsTheCommitsAndTabAgainGoesBack() {
        AppModel model = open();
        model.update(Command.VIEW_DIFF);
        Effect.LoadCommits load = Effects.find(model.update(Command.NEXT_TAB), Effect.LoadCommits.class);
        assertEquals(42, load.number());
        assertInstanceOf(PullPopup.Commits.class, pull(model).shownPopup().orElseThrow());
        assertInstanceOf(Effect.LoadDiff.class, model.update(Command.NEXT_TAB));
        assertInstanceOf(PullPopup.Diff.class, pull(model).shownPopup().orElseThrow());
    }

    @Test
    void enterOnACommitOpensItsDiffAndEscGoesBackToTheCommits() {
        AppModel model = open();
        model.update(Command.VIEW_DIFF);
        Effect.LoadCommits load = Effects.find(model.update(Command.NEXT_TAB), Effect.LoadCommits.class);
        model.onCommits(load.requestId(), commits());
        model.update(Command.MOVE_DOWN);
        Effect.LoadCommitDiff diff = Effects.find(model.update(Command.OPEN), Effect.LoadCommitDiff.class);
        assertEquals("bbbbbbb222", diff.sha());
        model.onDiff(diff.requestId(), files());
        PullPopup.Commits commits = assertInstanceOf(
                PullPopup.Commits.class, pull(model).shownPopup().orElseThrow());
        assertEquals(2, commits.diff().orElseThrow().files().orElseThrow().size());

        model.update(Command.MOVE_DOWN, 10, 80, 24);
        commits = (PullPopup.Commits) pull(model).shownPopup().orElseThrow();
        assertEquals(1, commits.diff().orElseThrow().cursor());
        Effect.OpenUrl url = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals("https://github.com/octocat/gh-luna/pull/42/commits/bbbbbbb222", url.url());
        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));

        model.update(Command.CLOSE_OVERLAY);
        commits = (PullPopup.Commits) pull(model).shownPopup().orElseThrow();
        assertTrue(commits.diff().isEmpty());
        assertEquals(1, commits.cursor());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(pull(model).popup().isEmpty());
    }

    @Test
    void anOlderCommitsAnswerIsDropped() {
        AppModel model = open();
        model.update(Command.VIEW_DIFF);
        Effect.LoadCommits first = Effects.find(model.update(Command.NEXT_TAB), Effect.LoadCommits.class);
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        model.onCommits(first.requestId(), commits());
        assertTrue(((PullPopup.Commits) pull(model).shownPopup().orElseThrow())
                .commits()
                .isEmpty());
    }

    @Test
    void noPopupOpensUnderTheHelp() {
        AppModel model = open();
        model.update(Command.TOGGLE_HELP);
        assertEquals(Effect.NONE, model.update(Command.VIEW_DIFF));
        model.update(Command.EDIT_TITLE);
        assertTrue(pull(model).popup().isEmpty());
    }
}

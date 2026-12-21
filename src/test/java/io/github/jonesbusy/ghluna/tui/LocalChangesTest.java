package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** On the overview of a clone, v shows what the clone changes against its last commit. */
class LocalChangesTest {

    private static final FileDiff APP =
            new FileDiff("src/App.java", "", "modified", 40, 0, Optional.of("@@ -0,0 +1,40 @@" + "\n+b".repeat(40)));
    private static final FileDiff README =
            new FileDiff("README.md", "", "modified", 1, 0, Optional.of("@@ -1 +1,2 @@\n a\n+b"));

    @Test
    void vReadsTheChangesOfTheClone() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadLocalDiff load = assertInstanceOf(Effect.LoadLocalDiff.class, model.update(Command.VIEW_DIFF));
        assertEquals(CloneFixtures.CLONE, load.checkout());
        model.onLocalDiff(load.requestId(), List.of(APP, README));
        RepoPopup.Changes changes = assertInstanceOf(
                RepoPopup.Changes.class, model.state().open().work().popup().orElseThrow());
        assertEquals(Optional.of(List.of(APP, README)), changes.diff().files());
        assertEquals(
                0, changes.diff().scroll(), "the folder under the cursor changed nothing: the diff starts at the top");

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void theDiffOpensAtTheFileUnderTheCursor() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        // README.md is the second row, after the src folder
        model.update(Command.MOVE_DOWN);
        Effect.LoadLocalDiff load = (Effect.LoadLocalDiff) model.update(Command.VIEW_DIFF);
        model.onLocalDiff(load.requestId(), List.of(APP, README));
        RepoPopup.Changes changes =
                (RepoPopup.Changes) model.state().open().work().popup().orElseThrow();
        int start = DiffText.layout(List.of(APP, README), AppView.readerTextWidth(80), false)
                .fileStarts()
                .get(1);
        assertTrue(changes.diff().scroll() > 0, "scrolled down");
        assertTrue(changes.diff().scroll() <= start, "no further than README.md");
    }

    @Test
    void theHintsKeepTheLayoutTheLocalDiffDraws() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadLocalDiff load = (Effect.LoadLocalDiff) model.update(Command.VIEW_DIFF);
        model.onLocalDiff(load.requestId(), List.of(APP, README));
        PullPopup.Diff diff =
                ((RepoPopup.Changes) model.state().open().work().popup().orElseThrow()).diff();
        DiffText.Layout drawn = DiffText.layout(diff, AppView.readerTextWidth(80), false);
        AppView.hintsFor(model.state(), 80);
        assertSame(
                drawn,
                DiffText.layout(diff, AppView.readerTextWidth(80), false),
                "the next frame does not lay the diff out again");
    }

    @Test
    void anAnswerForAnOlderDiffIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadLocalDiff first = (Effect.LoadLocalDiff) model.update(Command.VIEW_DIFF);
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadLocalDiff second = (Effect.LoadLocalDiff) model.update(Command.VIEW_DIFF);
        model.onLocalDiff(first.requestId(), List.of(APP));
        RepoPopup.Changes changes =
                (RepoPopup.Changes) model.state().open().work().popup().orElseThrow();
        assertTrue(changes.diff().files().isEmpty());
        model.onLocalDiffFailure(second.requestId(), "boom");
        changes = (RepoPopup.Changes) model.state().open().work().popup().orElseThrow();
        assertEquals(Optional.of("boom"), changes.diff().failure());
    }

    @Test
    void tabAndOpenInTheBrowserDoNothingInTheLocalDiff() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadLocalDiff load = (Effect.LoadLocalDiff) model.update(Command.VIEW_DIFF);
        model.onLocalDiff(load.requestId(), List.of(APP));
        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));
        assertEquals(Effect.NONE, model.update(Command.OPEN_BROWSER));
        assertInstanceOf(
                RepoPopup.Changes.class, model.state().open().work().popup().orElseThrow());
    }
}

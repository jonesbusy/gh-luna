package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.Conflict;
import io.github.jonesbusy.ghluna.git.MergeConflicts;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The diff of a pull request GitHub says conflicts names the files that do, and shows each conflicting region. */
class DiffConflictsTest {

    private static final FileDiff CHANGED =
            new FileDiff("src/App.java", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+new"));

    static final Conflict APP = new Conflict(
            "src/App.java",
            Conflict.Kind.CONTENT,
            List.of(new Conflict.Hunk(
                    List.of("class App {"),
                    List.of("    mine();"),
                    List.of("    old();"),
                    List.of("    theirs();"),
                    List.of("}"))));

    static AppModel conflicting() {
        return PullFixtures.openPull(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, Optional.of(false), "dirty", false)));
    }

    private static PullPopup.Diff diff(AppModel model) {
        return (PullPopup.Diff)
                model.state().open().work().pull().orElseThrow().popup().orElseThrow();
    }

    private static List<String> texts(PullPopup.Diff diff) {
        return DiffText.layout(diff, 80, true).rows().stream()
                .map(DiffText.Row::text)
                .toList();
    }

    @Test
    void vAsksForTheConflictsOnlyWhenGitHubSaysThePullRequestConflicts() {
        Effect.LoadDiff conflicting =
                assertInstanceOf(Effect.LoadDiff.class, conflicting().update(Command.VIEW_DIFF));
        assertTrue(conflicting.conflicting().isPresent());

        Effect.LoadDiff clean = assertInstanceOf(
                Effect.LoadDiff.class,
                PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean())).update(Command.VIEW_DIFF));
        assertTrue(clean.conflicting().isEmpty());
    }

    @Test
    void theConflictsComeFirstThenTheIndexAndThePatches() {
        AppModel model = conflicting();
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(CHANGED));
        assertEquals(
                "⋯ Finding the files that conflict with main",
                texts(diff(model)).getFirst());

        model.onConflicts(load.requestId(), new MergeConflicts.Report(List.of(APP), 0), true);

        List<String> texts = texts(diff(model));
        assertEquals("✗ Conflicts with main: 1 file", texts.get(0));
        assertEquals("  ✗ src/App.java  1 conflict", texts.get(1));
        assertEquals("M src/App.java +1 -1", texts.get(3));
        int region = texts.indexOf("▌ ✗ src/App.java  1 conflict with main");
        assertEquals(
                List.of(
                        "@@ conflict 1 of 1",
                        " class App {",
                        "<<<<<<< this pull request",
                        "     mine();",
                        "||||||| merge base",
                        "     old();",
                        "=======",
                        "     theirs();",
                        ">>>>>>> main",
                        " }"),
                texts.subList(region + 1, region + 11));
        assertTrue(DiffText.layout(diff(model), 80, true).fileStarts().contains(region));
    }

    @Test
    void theSummarySaysWhatItCouldNotCheck() {
        AppModel model = conflicting();
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(CHANGED));
        model.onConflicts(load.requestId(), new MergeConflicts.Report(List.of(), 3), false);

        List<String> texts = texts(diff(model));
        assertTrue(texts.getFirst().startsWith("GitHub says this pull request conflicts with main"), texts.getFirst());
        assertTrue(
                texts.stream().anyMatch(text -> text.startsWith("3 more files changed on both sides")),
                texts.toString());
        assertTrue(texts.stream().anyMatch(text -> text.contains("some conflicts may be")), texts.toString());
    }

    @Test
    void aFailureIsSaidAndAnAnswerForAnotherDiffIsDropped() {
        AppModel model = conflicting();
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(CHANGED));
        model.onConflicts(load.requestId() + 1, new MergeConflicts.Report(List.of(APP), 0), true);
        assertTrue(diff(model).conflicts().orElseThrow().report().isEmpty());

        model.onConflictsFailure(load.requestId(), "rate limited");
        assertEquals(
                "Cannot tell which files conflict with main: rate limited",
                texts(diff(model)).getFirst());
    }

    @Test
    void aDeletedOrBinaryFileIsNamedWithoutRegions() {
        AppModel model = conflicting();
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(CHANGED));
        model.onConflicts(
                load.requestId(),
                new MergeConflicts.Report(
                        List.of(
                                new Conflict("gone.txt", Conflict.Kind.DELETED_BY_OURS, List.of()),
                                new Conflict("kept.txt", Conflict.Kind.DELETED_BY_THEIRS, List.of()),
                                new Conflict("logo.png", Conflict.Kind.BINARY, List.of())),
                        0),
                true);

        List<String> texts = texts(diff(model));
        assertEquals("  ✗ gone.txt  deleted here, changed on main", texts.get(1));
        assertEquals("  ✗ kept.txt  changed here, deleted on main", texts.get(2));
        assertEquals("  ✗ logo.png  binary, changed on both sides", texts.get(3));
        assertTrue(texts.stream().noneMatch(text -> text.startsWith("▌ ✗")), texts.toString());
    }
}

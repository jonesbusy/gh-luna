package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** On the overview of a clone, e opens the file under the cursor, or the one in the viewer, in the user's editor. */
class EditFileTest {

    @Test
    void eOnAFileOfTheOverviewOpensTheEditor() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        // README.md is the second row, after the src folder
        model.update(Command.MOVE_DOWN);
        Effect.EditFile edit = assertInstanceOf(Effect.EditFile.class, model.update(Command.EDIT_TITLE));
        assertEquals(new Effect.EditFile(CloneFixtures.CLONE, "README.md"), edit);
    }

    @Test
    void eOnAFolderDoesNothing() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertEquals(Effect.NONE, model.update(Command.EDIT_TITLE));
    }

    @Test
    void eInTheFileViewerOpensTheEditorOnThatFile() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), "old\n");
        assertEquals(new Effect.EditFile(CloneFixtures.CLONE, "README.md"), model.update(Command.EDIT_TITLE));
    }

    @Test
    void backFromTheEditorTheViewerAndTheCloneAreReadAgain() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), "old\n");

        Effect.Batch batch = assertInstanceOf(
                Effect.Batch.class, model.onEdited(CloneFixtures.CLONE, "README.md", Optional.empty()));
        Effect.ReadFile again = batch.effects().stream()
                .filter(Effect.ReadFile.class::isInstance)
                .map(Effect.ReadFile.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals("README.md", again.path());
        assertTrue(batch.effects().stream().anyMatch(Effect.LoadClone.class::isInstance), "the clone is read again");
        model.onFile(again.requestId(), "new\n");
        assertEquals(
                Optional.of("new\n"),
                ((RepoPopup.File) model.state().repoPopup().orElseThrow()).text());
    }

    @Test
    void backFromTheEditorTheViewerKeepsTheFileAndItsPlaceWhileItIsReadAgain() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), "line\n".repeat(200));
        model.update(Command.PAGE_DOWN);
        int scroll = ((RepoPopup.File) model.state().repoPopup().orElseThrow()).scroll();
        assertTrue(scroll > 0);

        Effect.Batch batch = (Effect.Batch) model.onEdited(CloneFixtures.CLONE, "README.md", Optional.empty());
        RepoPopup.File rereading = (RepoPopup.File) model.state().repoPopup().orElseThrow();
        assertEquals(Optional.of("line\n".repeat(200)), rereading.text());
        assertEquals(scroll, rereading.scroll());

        Effect.ReadFile again = batch.effects().stream()
                .filter(Effect.ReadFile.class::isInstance)
                .map(Effect.ReadFile.class::cast)
                .findFirst()
                .orElseThrow();
        model.onFile(again.requestId(), "line\n".repeat(201));
        assertEquals(scroll, ((RepoPopup.File) model.state().repoPopup().orElseThrow()).scroll());
    }

    @Test
    void backFromTheEditorTheCloneIsReadAgainEvenWhileAnEarlierReadRuns() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.REFRESH);
        assertTrue(model.state().open().progress().busy());

        Effect edited = model.onEdited(CloneFixtures.CLONE, "README.md", Optional.empty());

        assertEquals(
                Optional.of(CloneFixtures.CLONE),
                Effects.find(edited, Effect.LoadRepo.class).path(),
                "the clone is read again");
    }

    @Test
    void anEditorThatFailsIsReported() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onEdited(CloneFixtures.CLONE, "README.md", Optional.of("Cannot start vi: not found"));
        AppState.OpenRepo.Note note = model.state().open().note().orElseThrow();
        assertEquals("Cannot start vi: not found", note.text());
        assertFalse(note.ok());
    }

    @Test
    void anAnswerForAnotherCloneIsIgnored() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertEquals(Effect.NONE, model.onEdited(Path.of("/elsewhere"), "README.md", Optional.of("failed")));
        assertTrue(model.state().open().note().isEmpty());
    }

    @Test
    void anEditWhileTheRepositoryIsReadReplacesThatRead() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        long before = Effects.find(model.update(Command.REFRESH), Effect.LoadRepo.class)
                .requestId();

        Effect after = model.onEdited(CloneFixtures.CLONE, "README.md", Optional.empty());

        assertTrue(Effects.find(after, Effect.LoadRepo.class).requestId() > before, "it started before the edit");
    }
}

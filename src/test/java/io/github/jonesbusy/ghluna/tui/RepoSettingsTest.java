package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.CommitText;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoSettings;
import io.github.jonesbusy.ghluna.github.RepoSettings.Flag;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The settings of a repository: the comma on the overview opens them, space changes one, and nothing reaches GitHub
 * before Enter reviews the changes and Enter confirms them.
 */
class RepoSettingsTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final RepoSettings SETTINGS = new RepoSettings(
            "A read-only terminal UI for GitHub",
            Optional.of(new RepoSettings.Merge(
                    Set.of(Flag.MERGE_COMMITS, Flag.SQUASH, Flag.REBASE),
                    Map.of(
                            MergeMethod.MERGE,
                            CommitText.MERGE_DEFAULT,
                            MergeMethod.SQUASH,
                            CommitText.SQUASH_DEFAULT))),
            true,
            false);

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 100, 30), 100, 30));
    }

    private static AppModel popupWith(RepoSettings settings) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        CloneFixtures.answerTopics(model, List.of("java"));
        Effect.LoadSettings load = assertInstanceOf(Effect.LoadSettings.class, model.update(Command.SETTINGS));
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        model.onSettings(load.requestId(), settings);
        return model;
    }

    private static RepoPopup.Settings popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Settings.class, model.state().repoPopup().orElseThrow());
    }

    private static void press(AppModel model, Command command, int times) {
        for (int count = 0; count < times; count++) {
            assertEquals(Effect.NONE, model.update(command));
        }
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static Optional<String> note(AppModel model) {
        return popup(model).note().map(AppState.OpenRepo.Note::text);
    }

    @Test
    void spaceChangesASettingAndNothingIsSentBeforeTheConfirmation() {
        AppModel model = popupWith(SETTINGS);
        // Description, merge commits, its message, squash
        press(model, Command.MOVE_DOWN, 1);
        press(model, Command.MARK, 1);
        assertEquals(Map.of(Flag.MERGE_COMMITS, false), popup(model).changes().flags());
        press(model, Command.OPEN, 1);
        assertTrue(popup(model).proposed());
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        assertTrue(frame(model).contains("Change the settings of octocat/gh-luna?"), frame(model));
        assertTrue(frame(model).contains("Allow merge commits: off"), frame(model));

        Effect.ChangeSettings change = assertInstanceOf(Effect.ChangeSettings.class, model.update(Command.OPEN));
        assertEquals(PullFixtures.GH_LUNA, change.repo());
        assertEquals(
                new RepoSettings.Changes(Optional.empty(), Map.of(Flag.MERGE_COMMITS, false), List.of()),
                change.changes());
        // Keys wait while GitHub answers
        press(model, Command.OPEN, 1);
        press(model, Command.CLOSE_OVERLAY, 1);

        RepoSettings after = SETTINGS.toggled(Flag.MERGE_COMMITS);
        model.onSettingsChanged(change.requestId() + 1, SETTINGS);
        assertTrue(popup(model).running().isPresent(), "another request's answer is dropped");
        model.onSettingsChanged(change.requestId(), after);
        assertEquals(Optional.of(after), popup(model).saved());
        assertTrue(popup(model).changes().isEmpty());
        assertEquals(Optional.of("Settings changed"), note(model));
    }

    @Test
    void theDescriptionIsEditedInItsRowThenShownOnTheOverview() {
        AppModel model = popupWith(SETTINGS);
        press(model, Command.MOVE_DOWN, 3);
        press(model, Command.EDIT_TITLE, 1);
        assertTrue(model.state().editingText());
        assertEquals(KeyMap.SETTINGS_DESCRIPTION_HINTS, AppView.hintsFor(model.state()));
        type(model, ", fast");
        model.update(new Action.Paste("\nand\tsmall"));
        press(model, Command.OPEN, 1);
        assertFalse(model.state().editingText());
        String text = "A read-only terminal UI for GitHub, fast and small";
        assertEquals(Optional.of(text), popup(model).changes().description());

        press(model, Command.OPEN, 1);
        Effect.ChangeSettings change = assertInstanceOf(Effect.ChangeSettings.class, model.update(Command.OPEN));
        model.onSettingsChanged(change.requestId(), SETTINGS.withDescription(text));
        RepoInfo.Details details =
                (RepoInfo.Details) model.state().open().info().orElseThrow();
        assertEquals(Optional.of(text), details.description());
        assertEquals(Optional.of(List.of("java")), details.topics());
    }

    @Test
    void escInTheDescriptionDropsWhatWasTypedOnly() {
        AppModel model = popupWith(SETTINGS);
        press(model, Command.MARK, 1);
        type(model, "!");
        press(model, Command.CLOSE_OVERLAY, 1);
        assertTrue(popup(model).editing().isEmpty());
        assertTrue(popup(model).changes().isEmpty());
        press(model, Command.CLOSE_OVERLAY, 1);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void aDescriptionPastGitHubsLimitStaysInTheEditor() {
        AppModel model = popupWith(SETTINGS.withDescription(""));
        press(model, Command.EDIT_TITLE, 1);
        model.update(new Action.Paste("x".repeat(RepoSettings.DESCRIPTION_LIMIT + 2)));
        press(model, Command.OPEN, 1);
        assertTrue(popup(model).editing().isPresent());
        assertEquals(Optional.of("Too long by 2: GitHub takes 350 characters"), note(model));
        press(model, Command.BACKSPACE, 2);
        press(model, Command.OPEN, 1);
        assertTrue(popup(model).editing().isEmpty());
    }

    @Test
    void spaceOnAMessageTakesTheNextOneUnlessItsMethodIsOff() {
        AppModel model = popupWith(SETTINGS);
        press(model, Command.MOVE_DOWN, 4);
        press(model, Command.MARK, 1);
        assertEquals(List.of(CommitText.SQUASH_TITLE), popup(model).changes().messages());
        press(model, Command.MARK, 3);
        assertTrue(popup(model).changes().isEmpty(), "the messages come round");

        press(model, Command.MOVE_UP, 1);
        press(model, Command.MARK, 1);
        press(model, Command.MOVE_DOWN, 1);
        press(model, Command.MARK, 1);
        assertEquals(Optional.of("Allow this merge method first"), note(model));
    }

    @Test
    void aRepositoryKeepsAtLeastOneMergeMethod() {
        AppModel model = popupWith(SETTINGS);
        press(model, Command.MOVE_DOWN, 1);
        press(model, Command.MARK, 1);
        press(model, Command.MOVE_DOWN, 2);
        press(model, Command.MARK, 1);
        press(model, Command.MOVE_DOWN, 2);
        press(model, Command.MARK, 1);
        press(model, Command.OPEN, 1);
        assertFalse(popup(model).proposed());
        assertEquals(Optional.of("GitHub needs at least one merge method"), note(model));
    }

    @Test
    void escAsksBeforeItDropsChangesThenClosesOntoTheOverview() {
        AppModel model = popupWith(SETTINGS);
        press(model, Command.END, 1);
        press(model, Command.MARK, 1);
        press(model, Command.OPEN, 1);
        press(model, Command.CLOSE_OVERLAY, 1);
        assertFalse(popup(model).proposed());
        assertEquals(KeyMap.settingsHints(true), AppView.hintsFor(model.state()));

        press(model, Command.CLOSE_OVERLAY, 1);
        assertTrue(frame(model).contains("Esc again drops your changes"), frame(model));
        press(model, Command.MOVE_UP, 1);
        assertFalse(popup(model).discarding(), "another key takes the question back");
        press(model, Command.CLOSE_OVERLAY, 2);
        assertTrue(model.state().repoPopup().isEmpty());
        assertTrue(model.state().onOverview());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "pull requests")));
    }

    @Test
    void refusedChangesStayInThePopupWithTheReason() {
        AppModel model = popupWith(SETTINGS);
        press(model, Command.END, 1);
        press(model, Command.MARK, 1);
        press(model, Command.OPEN, 1);
        Effect.ChangeSettings change = assertInstanceOf(Effect.ChangeSettings.class, model.update(Command.OPEN));
        model.onSettingsRefused(change.requestId(), "it needs admin rights on the repository");
        assertEquals(Optional.of("Not changed: it needs admin rights on the repository"), note(model));
        assertEquals(Map.of(Flag.DELETE_BRANCH, true), popup(model).changes().flags());
    }

    @Test
    void withoutTheRoleOrOnceArchivedTheSettingsAreReadOnly() {
        AppModel reader = popupWith(new RepoSettings("Text", Optional.empty(), false, false));
        assertEquals(1, popup(reader).rows().size());
        press(reader, Command.MARK, 1);
        press(reader, Command.EDIT_TITLE, 1);
        assertTrue(popup(reader).editing().isEmpty());
        assertEquals(KeyMap.settingsHints(false), AppView.hintsFor(reader.state()));
        assertTrue(frame(reader).contains("Read-only: only its admins change the settings"), frame(reader));
        assertTrue(frame(reader).contains("GitHub shows the merge settings to who can push only"), frame(reader));

        AppModel archived = popupWith(new RepoSettings("Text", SETTINGS.merge(), true, true));
        press(archived, Command.MARK, 1);
        assertTrue(popup(archived).editing().isEmpty());
        assertTrue(frame(archived).contains("Read-only: the repository is archived"), frame(archived));
    }

    @Test
    void theKeyDoesNothingAwayFromTheOverview() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        assertEquals(Effect.NONE, model.update(Command.SETTINGS));
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"60,16", "80,24", "120,24"})
    void theSettingsPopup(int width, int height) throws IOException {
        AppModel model = popupWith(SETTINGS);
        press(model, Command.MOVE_DOWN, 3);
        press(model, Command.MARK, 1);
        press(model, Command.END, 1);
        press(model, Command.MARK, 1);
        ScreensGoldenTest.assertGolden("settings-" + width + "x" + height + ".txt", model, width, height);
    }

    @Test
    void theDescriptionEditor80x24() throws IOException {
        AppModel model = popupWith(SETTINGS);
        press(model, Command.EDIT_TITLE, 1);
        ScreensGoldenTest.assertGolden("settings-description-80x24.txt", model, 80, 24);
    }

    /** Every setting changed at once: the longest confirmation still shows its keys in the smallest terminal. */
    @Test
    void theLongestConfirmation60x16() throws IOException {
        AppModel model = popupWith(new RepoSettings(
                "Text", Optional.of(new RepoSettings.Merge(Set.of(Flag.REBASE), Map.of())), true, false));
        press(model, Command.EDIT_TITLE, 1);
        type(model, " and more".repeat(20));
        press(model, Command.OPEN, 1);
        for (int row = 1; row < popup(model).rows().size(); row++) {
            press(model, Command.MOVE_DOWN, 1);
            press(model, Command.MARK, 1);
        }
        press(model, Command.OPEN, 1);
        ScreensGoldenTest.assertGolden("settings-confirm-60x16.txt", model, 60, 16);
    }

    @Test
    void loadingAndFailure80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadSettings load = assertInstanceOf(Effect.LoadSettings.class, model.update(Command.SETTINGS));
        ScreensGoldenTest.assertGolden("settings-loading-80x24.txt", model, 80, 24);
        press(model, Command.MARK, 1);
        press(model, Command.OPEN, 1);
        model.onSettingsFailure(load.requestId(), "GitHub did not answer in time");
        ScreensGoldenTest.assertGolden("settings-failed-80x24.txt", model, 80, 24);
    }
}

package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The topics of a repository: shown on the overview, and changed in the popup l opens there. Typing a name the
 * repository lacks offers it, Delete offers to remove the topic under the cursor, and each change waits for Enter.
 */
class TopicsTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 100, 30), 100, 30));
    }

    /** The overview of a clone, its topics read as {@code topics}. */
    private static AppModel overview(String... topics) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        CloneFixtures.answerTopics(model, List.of(topics));
        return model;
    }

    /** The topics popup open, with {@code topics} read from GitHub. */
    private static AppModel popupWith(String... topics) {
        AppModel model = overview(topics);
        Effect.LoadTopics load = assertInstanceOf(Effect.LoadTopics.class, model.update(Command.EDIT_LABELS));
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        model.onTopics(load.requestId(), List.of(topics));
        return model;
    }

    private static RepoPopup.Topics popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Topics.class, model.state().repoPopup().orElseThrow());
    }

    private static Optional<List<String>> shownTopics(AppModel model) {
        return ((RepoInfo.Details) model.state().open().info().orElseThrow()).topics();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    @Test
    void theOverviewShowsTheTopicsOnceRead() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertTrue(frame(model).contains("Topics    asking GitHub"), frame(model));
        CloneFixtures.answerTopics(model, List.of("java", "tui"));
        assertTrue(frame(model).contains("Topics    java · tui"), frame(model));
        CloneFixtures.answerTopics(model, List.of());
        assertTrue(frame(model).contains("Topics    none"), frame(model));
    }

    @Test
    void aRefreshKeepsTheTopicsShownUntilTheyAreReadAgain() {
        AppModel model = overview("java");
        long id = model.state().open().requestId();
        model.onRepoInfo(id, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        assertEquals(Optional.of(List.of("java")), shownTopics(model));
    }

    @Test
    void topicsOfAnotherRequestAreIgnored() {
        AppModel model = overview("java");
        model.onRepoInfo(
                model.state().open().requestId() + 100,
                new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main")
                        .withTopics(List.of("stale")));
        assertEquals(Optional.of(List.of("java")), shownTopics(model));
    }

    @Test
    void lOnTheOverviewListsTheTopicsAndOffersATypedName() {
        AppModel model = popupWith("java", "tui");
        assertEquals(List.of("java", "tui"), popup(model).shown());
        assertTrue(model.state().filtering());

        type(model, "Quarkus");
        assertEquals(Optional.of("quarkus"), popup(model).newName());
        assertTrue(popup(model).onNew());
        assertTrue(frame(model).contains("+ add topic quarkus"), frame(model));
        assertEquals(KeyMap.topicHints(true, false), AppView.hintsFor(model.state()));
    }

    @Test
    void enterOnANewTopicProposesItThenAddsIt() {
        AppModel model = popupWith("java");
        type(model, "tui");
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(
                Optional.of(new RepoPopup.Topics.Change("tui", true)),
                popup(model).proposed());
        assertTrue(frame(model).contains("Add the topic tui to octocat/gh-luna?"), frame(model));
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));

        Effect.ChangeTopic change = assertInstanceOf(Effect.ChangeTopic.class, model.update(Command.OPEN));
        assertEquals(new Effect.ChangeTopic(change.requestId(), PullFixtures.GH_LUNA, "tui", true), change);
        // Keys wait while GitHub answers
        assertEquals(Effect.NONE, model.update(Command.OPEN));

        model.onTopicChanged(change.requestId(), List.of("java", "tui"), "Added the topic tui");
        RepoPopup.Topics topics = popup(model);
        assertEquals(Optional.of(List.of("java", "tui")), topics.topics());
        assertEquals("", topics.filter());
        assertEquals(Optional.of("tui"), topics.selected());
        assertEquals(Optional.of("Added the topic tui"), topics.note().map(AppState.OpenRepo.Note::text));
        assertEquals(Optional.of(List.of("java", "tui")), shownTopics(model));
    }

    @Test
    void deleteProposesRemovingTheTopicUnderTheCursor() {
        AppModel model = popupWith("java", "tui");
        model.update(Command.MOVE_DOWN);
        model.update(Command.DELETE);
        assertEquals(
                Optional.of(new RepoPopup.Topics.Change("tui", false)),
                popup(model).proposed());
        assertTrue(frame(model).contains("Remove the topic tui from octocat/gh-luna?"), frame(model));

        Effect.ChangeTopic change = assertInstanceOf(Effect.ChangeTopic.class, model.update(Command.OPEN));
        assertFalse(change.add());
        model.onTopicChanged(change.requestId(), List.of("java"), "Removed the topic tui");
        assertEquals(Optional.of(List.of("java")), popup(model).topics());
        assertEquals(Optional.of(List.of("java")), shownTopics(model));
    }

    @Test
    void aRefusedChangeKeepsTheTopicsWithGitHubsReason() {
        AppModel model = popupWith("java");
        model.update(Command.DELETE);
        Effect.ChangeTopic change = assertInstanceOf(Effect.ChangeTopic.class, model.update(Command.OPEN));
        model.onTopicRefused(change.requestId(), "it needs admin rights on the repository");
        RepoPopup.Topics topics = popup(model);
        assertEquals(Optional.of(List.of("java")), topics.topics());
        assertTrue(topics.typing());
        assertEquals(
                Optional.of("Not changed: it needs admin rights on the repository"),
                topics.note().map(AppState.OpenRepo.Note::text));
        assertEquals(Optional.of(List.of("java")), shownTopics(model));
    }

    @Test
    void aNameGitHubWouldRefuseIsNotOffered() {
        AppModel model = popupWith("java");
        type(model, "c++");
        assertTrue(popup(model).newName().isEmpty());
        assertTrue(popup(model).invalid());
        assertTrue(frame(model).contains("A topic is lowercase letters, digits and hyphens"), frame(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(popup(model).proposed().isEmpty());
    }

    @Test
    void aTopicTheRepositoryHasIsNotOfferedAgain() {
        AppModel model = popupWith("java");
        type(model, "JAVA");
        assertTrue(popup(model).newName().isEmpty());
        assertEquals(List.of("java"), popup(model).shown());
    }

    @Test
    void escCancelsTheProposalThenClearsTheFilterThenCloses() {
        AppModel model = popupWith("java");
        type(model, "tui");
        model.update(Command.OPEN);
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).proposed().isEmpty());
        assertEquals("tui", popup(model).filter());
        assertEquals(KeyMap.topicHints(true, false), AppView.hintsFor(model.state()));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", popup(model).filter());
        assertEquals(KeyMap.topicHints(false, true), AppView.hintsFor(model.state()));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "pull requests")));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void anAnswerForAClosedPopupIsDropped() {
        AppModel model = popupWith("java");
        model.update(Command.DELETE);
        Effect.ChangeTopic change = assertInstanceOf(Effect.ChangeTopic.class, model.update(Command.OPEN));
        // The popup cannot be left while the change runs; a later popup has its own request
        model.onTopicChanged(change.requestId() + 1, List.of(), "Removed the topic java");
        assertEquals(Optional.of(List.of("java")), popup(model).topics());
    }

    @Test
    void theTopicsKeyOnTheListsStillEditsLabels() {
        AppModel model = overview("java");
        model.update(Command.TAB_PULLS);
        assertFalse(model.update(Command.EDIT_LABELS) instanceof Effect.LoadTopics);
        assertFalse(model.state().repoPopup().orElse(null) instanceof RepoPopup.Topics);
    }

    @Test
    void topicsOnTheOverview80x24() throws IOException {
        ScreensGoldenTest.assertGolden("overview-topics-80x24.txt", overview("java", "terminal-ui", "github"), 80, 24);
    }

    @Test
    void topicsPopup80x24() throws IOException {
        AppModel model = popupWith("java", "terminal-ui", "github");
        type(model, "quarkus");
        ScreensGoldenTest.assertGolden("topics-80x24.txt", model, 80, 24);
    }

    @Test
    void topicRemovalConfirm80x24() throws IOException {
        AppModel model = popupWith("java", "terminal-ui", "github");
        model.update(Command.MOVE_DOWN);
        model.update(Command.DELETE);
        ScreensGoldenTest.assertGolden("topic-remove-confirm-80x24.txt", model, 80, 24);
    }
}

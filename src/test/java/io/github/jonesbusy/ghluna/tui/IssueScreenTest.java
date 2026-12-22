package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Enter on an issue opens its screen: the issue, its description and its comments. e and l edit the title and the
 * labels, i and u assign or unassign the user; each becomes a proposal that a second Enter sends.
 */
class IssueScreenTest {

    private static final List<Comment> COMMENTS = List.of(
            PullFixtures.comment("dave", "Same here", "2026-12-12T09:00:00Z"),
            PullFixtures.comment("erin", "Fixed on main?", "2026-12-11T09:00:00Z"));

    private static AppModel opened() {
        return IssueFixtures.opened(IssueFixtures.open(), COMMENTS);
    }

    private static IssueScreen issue(AppModel model) {
        return model.state().open().work().issue().orElseThrow();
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
    void enterOnTheIssuesTabOpensTheIssueAndAsksForItAndItsComments() {
        AppModel model = new AppModel(
                new AppModel.Startup(
                        java.nio.file.Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onIssues(id, new Items.Ready(List.of(IssueFixtures.item())));
        model.update(Command.TAB_ISSUES);
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.OPEN));
        assertEquals(7, load.number());
        assertEquals(IssueScreen.Part.all(), load.parts());
        assertFalse(issue(model).fromDashboard());
    }

    @Test
    void theDescriptionComesFirstThenTheCommentsNewestFirst() {
        IssueScreen screen = issue(opened());
        List<Comment> rows = screen.conversation();
        assertEquals(3, rows.size());
        assertEquals("It crashes **every** time.", rows.getFirst().body());
        assertTrue(screen.isDescription(0));
        assertEquals("dave", rows.get(1).author());
    }

    @Test
    void anAnswerToAnOlderRequestIsDropped() {
        AppModel model = IssueFixtures.opening();
        model.onIssueHead(IssueFixtures.request(model) - 1, IssueFixtures.open());
        assertTrue(issue(model).head().isEmpty());
    }

    @Test
    void aSlowReadFromAnEarlierOpeningDoesNotFillTheReopenedIssue() {
        AppModel model = IssueFixtures.opening();
        long first = IssueFixtures.request(model);
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadIssue reopened = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.OPEN));
        assertTrue(reopened.requestId() != first, "each opening asks under its own id");

        model.onIssueHead(first, IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), "stale"));
        assertTrue(issue(model).head().isEmpty(), "the earlier read is dropped");

        model.onIssueHead(reopened.requestId(), IssueFixtures.open());
        assertEquals(
                "It crashes **every** time.", issue(model).head().orElseThrow().body());
    }

    @Test
    void theScreenIsUpToDateOnceEveryPartAnswered() {
        AppModel model = IssueFixtures.opening();
        long id = IssueFixtures.request(model);
        model.onIssueHead(id, IssueFixtures.open());
        assertTrue(issue(model).updatedAt().isEmpty());
        model.onIssueComments(id, 7, COMMENTS);
        assertTrue(issue(model).updatedAt().isEmpty(), "the linked pull requests are still on their way");
        model.onIssueLinked(id, 7, List.of());
        assertTrue(issue(model).updatedAt().isEmpty(), "the timeline is still on its way");
        model.onIssueEvents(id, 7, List.of());
        assertTrue(issue(model).updatedAt().isPresent());
        assertFalse(issue(model).busy());
    }

    @Test
    void aFailedPartIsShownAndTheRestStays() {
        AppModel model = IssueFixtures.opening();
        long id = IssueFixtures.request(model);
        model.onIssueHead(id, IssueFixtures.open());
        model.onIssueFailure(id, 7, IssueScreen.Part.COMMENTS, "Not Found");
        assertEquals(Optional.of("Not Found"), issue(model).failure(IssueScreen.Part.COMMENTS));
        assertTrue(issue(model).head().isPresent());
    }

    @Test
    void enterReadsTheRowUnderTheCursorInFull() {
        AppModel model = opened();
        model.update(Command.OPEN);
        assertTrue(model.state().reader().orElseThrow().description());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        AppState.Reader reader = model.state().reader().orElseThrow();
        assertFalse(reader.description());
        assertEquals("erin", reader.comment().author());
    }

    @Test
    void escGoesBackToTheIssuesTab() {
        AppModel model = opened();
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().issue().isEmpty());
        assertEquals(Section.ISSUES, model.state().open().work().section());
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void tabLeavesTheIssueForTheRepositoryTabs() {
        AppModel model = opened();
        model.update(Command.NEXT_TAB);
        assertTrue(model.state().open().work().issue().isEmpty());
    }

    @Test
    void rReadsTheIssueAlone() {
        AppModel model = opened();
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.REFRESH));
        assertEquals(IssueScreen.Part.all(), load.parts());
        assertEquals(Effect.NONE, model.update(Command.REFRESH), "r waits for the running read");
    }

    @Test
    void oOpensTheIssueOnGitHub() {
        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, opened().update(Command.OPEN_BROWSER));
        assertEquals("https://github.com/octocat/gh-luna/issues/7", open.url());
    }

    @Test
    void aRenameIsProposedThenSentToTheIssue() {
        AppModel model = opened();
        model.update(Command.EDIT_TITLE);
        type(model, " again");
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.RENAME), issue(model).proposed());
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.RENAME, run.operation());
        assertEquals(7, run.number());
        assertEquals(Optional.of(new PullChange.Title("Crash on start again")), run.change());
        assertEquals(Optional.of(PullOperation.RENAME), issue(model).running());
    }

    @Test
    void aBlankTitleSaysAnIssueNeedsOne() {
        AppModel model = opened();
        model.update(Command.EDIT_TITLE);
        for (int i = 0; i < 20; i++) {
            model.update(Command.BACKSPACE);
        }
        model.update(Command.OPEN);
        assertEquals("An issue needs a title", issue(model).note().orElseThrow().text());
    }

    @Test
    void aLabelChangeIsProposedThenSent() {
        AppModel model = opened();
        Effect.LoadLabels load = assertInstanceOf(Effect.LoadLabels.class, model.update(Command.EDIT_LABELS));
        model.onLabels(load.requestId(), List.of("bug", "crash"));
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(Optional.of(new PullChange.Labels(List.of("crash"), List.of("bug"))), run.change());
    }

    @Test
    void escOnAProposedRenameGoesBackToTheEditor() {
        AppModel model = opened();
        model.update(Command.EDIT_TITLE);
        type(model, "!");
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(PullPopup.Title.class, issue(model).shownPopup().orElseThrow());
        assertTrue(model.state().editingText());
    }

    @Test
    void iProposesAssigningTheIssueAndEnterSendsIt() {
        AppModel model = opened();
        model.update(Command.ASSIGN);
        assertEquals(Optional.of(PullOperation.ASSIGN), issue(model).proposed());
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.ASSIGN, run.operation());
        assertTrue(run.change().isEmpty());
    }

    @Test
    void pullRequestKeysDoNothingOnAnIssue() {
        AppModel model = opened();
        model.update(Command.APPROVE);
        model.update(Command.MERGE);
        assertEquals(Effect.NONE, model.update(Command.VIEW_DIFF));
        assertTrue(issue(model).proposed().isEmpty());
        assertTrue(issue(model).popup().isEmpty());
    }

    @Test
    void aDoneRenameReadsTheIssueAndTheListsAgain() {
        AppModel model = opened();
        model.update(Command.EDIT_TITLE);
        type(model, "!");
        model.update(Command.OPEN);
        Effect.RunIssue run = (Effect.RunIssue) model.update(Command.OPEN);
        List<Effect> effects = flatten(model.onIssueActionDone(
                new PullActionResult(run.requestId(), PullOperation.RENAME, 7, true, "Renamed #7")));
        assertTrue(effects.stream().anyMatch(Effect.LoadWork.class::isInstance), effects.toString());
        Effect.LoadIssue reload = effects.stream()
                .filter(Effect.LoadIssue.class::isInstance)
                .map(Effect.LoadIssue.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(Set.of(IssueScreen.Part.HEAD, IssueScreen.Part.EVENTS), reload.parts());
        assertEquals("Renamed #7", issue(model).note().orElseThrow().text());
        assertTrue(issue(model).running().isEmpty());
    }

    @Test
    void aRefusedChangeShowsGitHubsReason() {
        AppModel model = opened();
        model.update(Command.ASSIGN);
        Effect.RunIssue run = (Effect.RunIssue) model.update(Command.OPEN);
        model.onIssueActionDone(new PullActionResult(
                run.requestId(), PullOperation.ASSIGN, 7, false, "Assign to you failed: Forbidden"));
        assertFalse(issue(model).note().orElseThrow().ok());
    }

    @Test
    void aClosedIssueCanStillBeRenamed() {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.CLOSED, "completed", List.of(), List.of(), ""), List.of());
        model.update(Command.EDIT_TITLE);
        type(model, "!");
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.RENAME), issue(model).proposed());
    }

    @Test
    void theEditorsWaitForTheIssue() {
        AppModel model = IssueFixtures.opening();
        model.update(Command.EDIT_LABELS);
        assertTrue(issue(model).popup().isEmpty());
        assertEquals(
                "Still loading the issue", issue(model).note().orElseThrow().text());
    }
}

package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.IssueDraft;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** n on an issue: the new issue flow, then GitHub adds the new issue as a sub-issue of the one on screen. */
class NewSubIssueTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static AppModel issue() {
        return IssueFixtures.opened(IssueFixtures.open(), List.of());
    }

    /** #7 on screen, n, no template, a title typed and proposed. */
    private static AppModel proposed() {
        AppModel model = issue();
        Effect.LoadIssueTemplates load = assertInstanceOf(Effect.LoadIssueTemplates.class, model.update(Command.FORK));
        model.onIssueTemplates(load.requestId(), IssueTemplates.none("octocat/gh-luna"));
        "Split the parser".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        model.update(Command.SAVE);
        return model;
    }

    private static RepoPopup.NewIssue popup(AppModel model) {
        return (RepoPopup.NewIssue) model.state().repoPopup().orElseThrow();
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void nOnAnIssueOpensTheNewIssuePopupForASubIssue() {
        AppModel model = issue();
        Effect.LoadIssueTemplates load = assertInstanceOf(Effect.LoadIssueTemplates.class, model.update(Command.FORK));
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        model.onIssueTemplates(load.requestId(), IssueTemplates.none("octocat/gh-luna"));
        assertEquals(Optional.of(7), popup(model).parent());
        assertTrue(model.state().editingText());
        assertTrue(frame(model).contains("New sub-issue of #7 in octocat/gh-luna"), frame(model));
    }

    @Test
    void nWaitsForTheIssue() {
        AppModel model = IssueFixtures.opening();
        assertEquals(Effect.NONE, model.update(Command.FORK));
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void theConfirmationNamesTheParentAndEnterSendsIt() {
        AppModel model = proposed();
        assertTrue(popup(model).proposed());
        String frame = frame(model);
        assertTrue(frame.contains("Create the issue “Split the parser” in octocat/gh-luna as"), frame);
        assertTrue(frame.contains("a sub-issue of #7?"), frame);

        Effect.CreateIssue create = assertInstanceOf(Effect.CreateIssue.class, model.update(Command.OPEN));
        assertEquals(Optional.of(7), create.parent());
        assertEquals("Split the parser", create.draft().title());
    }

    @Test
    void theParentStaysOnScreenAndReadsItsLinkedItemsAgain() {
        AppModel model = proposed();
        Effect.CreateIssue create = assertInstanceOf(Effect.CreateIssue.class, model.update(Command.OPEN));

        Effect after = model.onIssueCreated(
                create.requestId(),
                new IssueDraft.Created(4200, 42, "https://github.com/octocat/gh-luna/issues/42", Optional.empty()),
                Optional.empty());

        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertEquals(7, issue.number());
        assertEquals(
                "Created #42 as a sub-issue of #7", issue.note().orElseThrow().text());
        assertTrue(model.state().open().work().popup().isEmpty());
        List<Effect> effects = assertInstanceOf(Effect.Batch.class, after).effects();
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, effects.getFirst());
        assertEquals(Set.of(IssueScreen.Part.LINKED), load.parts());
        assertEquals(7, load.number());
    }

    @Test
    void aSubIssueGitHubCouldNotLinkIsStillReported() {
        AppModel model = proposed();
        Effect.CreateIssue create = assertInstanceOf(Effect.CreateIssue.class, model.update(Command.OPEN));

        model.onIssueCreated(
                create.requestId(),
                new IssueDraft.Created(4200, 42, "https://github.com/octocat/gh-luna/issues/42", Optional.empty()),
                Optional.of("Parent cannot have more than 100 sub-issues"));

        Note note = model.state().open().work().issue().orElseThrow().note().orElseThrow();
        assertFalse(note.ok());
        assertEquals("Created #42; not added as a sub-issue: Parent cannot have more than 100 sub-issues", note.text());
    }

    @Test
    void escClosesThePopupBackToTheIssue() {
        AppModel model = issue();
        Effect.LoadIssueTemplates load = assertInstanceOf(Effect.LoadIssueTemplates.class, model.update(Command.FORK));
        model.onIssueTemplates(load.requestId(), IssueTemplates.none("octocat/gh-luna"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
    }

    @Test
    void theStatusBarOffersNOnceTheIssueArrived() {
        AppModel model =
                IssueFixtures.opened(IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), ""), List.of());
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        String wide = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 160, 24), 160, 24));
        assertTrue(wide.contains("sub-issue"), wide);
    }
}

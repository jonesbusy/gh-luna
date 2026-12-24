package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.IssueDraft;
import io.github.jonesbusy.ghluna.github.IssueTemplate;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * n on the issues tab: the template chooser, then the editor filled with the chosen template, then the confirmation.
 * Only Enter in the confirmation creates the issue.
 */
class NewIssueTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final IssueTemplate BUG = new IssueTemplate(
            "1-bug.yml",
            "Bug report",
            "Something does not work",
            "[Bug]: ",
            "### Version\n\n<!-- Required -->\n\n\n### What happened\n\n\n",
            List.of("bug"),
            List.of(),
            Optional.of("Bug"));

    private static final IssueTemplate FEATURE = new IssueTemplate(
            "2-feature.md",
            "Feature request",
            "I have a suggestion",
            "",
            "Describe it\n",
            List.of(),
            List.of(),
            Optional.empty());

    private static final IssueTemplates TEMPLATES = new IssueTemplates(
            List.of(BUG, FEATURE),
            true,
            List.of(new IssueTemplates.Link("Ask a question", "https://forum.example.org", "Questions go here")),
            "octocat/gh-luna");

    private static AppModel issuesTab() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Command.TAB_ISSUES);
        return model;
    }

    /** n, then GitHub's templates. */
    private static AppModel chooser(IssueTemplates templates) {
        AppModel model = issuesTab();
        Effect.LoadIssueTemplates load = assertInstanceOf(Effect.LoadIssueTemplates.class, model.update(Command.FORK));
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        model.onIssueTemplates(load.requestId(), templates);
        return model;
    }

    private static RepoPopup.NewIssue popup(AppModel model) {
        return (RepoPopup.NewIssue) model.state().repoPopup().orElseThrow();
    }

    private static RepoPopup.NewIssue.Draft draft(AppModel model) {
        return popup(model).draft().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void nListsTheTemplatesThenTheBlankIssueAndTheContactLinks() {
        AppModel model = chooser(TEMPLATES);
        assertEquals(List.of(BUG, FEATURE, IssueTemplate.blank()), popup(model).choices());
        assertFalse(model.state().editingText(), "the chooser takes keys, not text");
        String frame = frame(model);
        assertTrue(frame.contains("New issue in octocat/gh-luna"), frame);
        assertTrue(frame.contains("Bug report · Something does not work"), frame);
        assertTrue(frame.contains("Blank issue · Start from nothing"), frame);
        assertTrue(frame.contains("↗ Ask a question"), frame);
    }

    @Test
    void theChooserWaitsForTheTemplates() {
        AppModel model = issuesTab();
        model.update(Command.FORK);
        assertTrue(popup(model).loading());
        assertTrue(frame(model).contains("Reading the issue templates"), frame(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
    }

    @Test
    void nDoesNothingOnTheOtherTabs() {
        AppModel model = issuesTab();
        model.update(Command.TAB_PULLS);
        assertEquals(Effect.NONE, model.update(Command.FORK));
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void enterOnATemplateFillsTheEditorAndPutsTheCursorOnTheFirstAnswer() {
        AppModel model = chooser(TEMPLATES);
        model.update(Command.OPEN);
        RepoPopup.NewIssue.Draft draft = draft(model);
        assertEquals(BUG, draft.template());
        assertEquals("[Bug]: ", draft.title().text());
        assertEquals(BUG.body(), draft.body().text());
        assertFalse(draft.onTitle(), "the title is set: the cursor goes to the first answer");
        assertEquals(3, draft.body().row());
        assertTrue(model.state().editingText());
        String frame = frame(model);
        assertTrue(frame.contains("New issue in octocat/gh-luna · Bug report"), frame);
        assertTrue(frame.contains("### Version"), frame);
        assertTrue(frame.contains("labels bug · type Bug"), frame);
    }

    @Test
    void aTemplateWithoutTitleStartsOnTheTitle() {
        AppModel model = chooser(TEMPLATES);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(draft(model).onTitle());
        type(model, "Dark mode");
        model.update(Command.NEXT_TAB);
        type(model, "Please. ");
        assertEquals("Dark mode", draft(model).title().text());
        assertEquals("Please. Describe it\n", draft(model).body().text());
    }

    @Test
    void tabFromTheTitleLandsOnTheFirstAnswer() {
        IssueTemplate untitled = new IssueTemplate(
                BUG.file(), BUG.name(), BUG.about(), "", BUG.body(), BUG.labels(), BUG.assignees(), BUG.type());
        AppModel model = chooser(new IssueTemplates(List.of(untitled), true, List.of(), "octocat/gh-luna"));
        model.update(Command.OPEN);
        assertTrue(draft(model).onTitle());
        model.update(Command.NEXT_TAB);
        assertEquals(3, draft(model).body().row());
    }

    @Test
    void oOnAContactLinkOpensItInTheBrowserAndEnterDoesNot() {
        AppModel model = chooser(TEMPLATES);
        model.update(Command.END);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals("https://forum.example.org", open.url());
        assertTrue(popup(model).draft().isEmpty());
    }

    @Test
    void ctrlSProposesTheIssueAndEnterCreatesIt() {
        AppModel model = chooser(TEMPLATES);
        model.update(Command.OPEN);
        type(model, "1.2.3");
        model.update(Command.NEXT_TAB);
        model.update(Command.END);
        type(model, "It crashes");
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertTrue(popup(model).proposed());
        assertFalse(model.state().editingText(), "the confirmation takes Enter and Esc");
        String frame = frame(model);
        assertTrue(frame.contains("Create the issue “[Bug]: It crashes” in octocat/gh-luna?"), frame);
        assertTrue(frame.contains("labels bug, type Bug"), frame);

        Effect.CreateIssue create = assertInstanceOf(Effect.CreateIssue.class, model.update(Command.OPEN));
        assertEquals(
                new IssueDraft(
                        "[Bug]: It crashes",
                        "### Version\n\n<!-- Required -->\n1.2.3\n\n### What happened\n\n\n",
                        List.of("bug"),
                        List.of(),
                        Optional.of("Bug")),
                create.draft());
        assertTrue(popup(model).running().isPresent());
        assertTrue(frame(model).contains("Creating the issue"), frame(model));

        Effect after = model.onIssueCreated(
                create.requestId(),
                new IssueDraft.Created(7700, 77, "https://github.com/octocat/gh-luna/issues/77", Optional.empty()));
        assertInstanceOf(Effect.Batch.class, after);
        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertEquals(77, issue.number());
        assertEquals("Created #77", issue.note().orElseThrow().text());
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void anIssueAssignedToTheUserJoinsTheAssignedTileAtOnce() {
        IssueTemplate mine = new IssueTemplate(
                "3-task.md", "Task", "A task for me", "", "", List.of("chore"), List.of("Octocat"), Optional.empty());
        AppModel model = issuesTab();
        model.onRemote(model.state().picker().requestId(), new RepoListing.Listed("octocat", "test", List.of()));
        long dashboard = model.state().dashboard().requestId();
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboard(dashboard, group, new Items.Ready(List.of()));
        }
        Effect.LoadIssueTemplates load = assertInstanceOf(Effect.LoadIssueTemplates.class, model.update(Command.FORK));
        model.onIssueTemplates(load.requestId(), new IssueTemplates(List.of(mine), true, List.of(), "octocat/gh-luna"));
        model.update(Command.OPEN);
        type(model, "Write the notes");
        model.update(Command.SAVE);
        Effect.CreateIssue create = assertInstanceOf(Effect.CreateIssue.class, model.update(Command.OPEN));

        model.onIssueCreated(
                create.requestId(),
                new IssueDraft.Created(7800, 78, "https://github.com/octocat/gh-luna/issues/78", Optional.empty()));

        List<WorkItem> assigned = model.state().dashboard().rows(Dashboard.Group.ASSIGNED);
        assertEquals(1, assigned.size());
        WorkItem item = assigned.getFirst();
        assertEquals(78, item.number());
        assertEquals(PullFixtures.GH_LUNA, item.repo());
        assertEquals("Write the notes", item.title());
        assertEquals(WorkItem.Kind.ISSUE, item.kind());
        assertEquals(List.of("chore"), item.labels());
    }

    @Test
    void anIssueAssignedToSomeoneElseLeavesTheAssignedTileAlone() {
        AppModel model = issuesTab();
        model.onRemote(model.state().picker().requestId(), new RepoListing.Listed("octocat", "test", List.of()));
        long dashboard = model.state().dashboard().requestId();
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboard(dashboard, group, new Items.Ready(List.of()));
        }
        Effect.LoadIssueTemplates load = assertInstanceOf(Effect.LoadIssueTemplates.class, model.update(Command.FORK));
        model.onIssueTemplates(load.requestId(), TEMPLATES);
        model.update(Command.OPEN);
        model.update(Command.SAVE);
        Effect.CreateIssue create = assertInstanceOf(Effect.CreateIssue.class, model.update(Command.OPEN));

        model.onIssueCreated(
                create.requestId(),
                new IssueDraft.Created(7900, 79, "https://github.com/octocat/gh-luna/issues/79", Optional.empty()));

        assertTrue(model.state().dashboard().rows(Dashboard.Group.ASSIGNED).isEmpty());
    }

    @Test
    void escInTheConfirmationGoesBackToTheEditor() {
        AppModel model = chooser(TEMPLATES);
        model.update(Command.OPEN);
        model.update(Command.SAVE);
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(popup(model).proposed());
        assertTrue(model.state().editingText());
    }

    @Test
    void aBlankTitleIsRefusedBeforeTheConfirmation() {
        AppModel model = chooser(TEMPLATES);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertFalse(popup(model).proposed());
        assertEquals(Optional.of("An issue needs a title"), popup(model).note());
        assertTrue(frame(model).contains("An issue needs a title"), frame(model));
    }

    @Test
    void aRefusedIssueKeepsTheTextAndShowsGitHubsReason() {
        AppModel model = chooser(TEMPLATES);
        model.update(Command.OPEN);
        model.update(Command.SAVE);
        Effect.CreateIssue create = assertInstanceOf(Effect.CreateIssue.class, model.update(Command.OPEN));
        model.onIssueRefused(create.requestId(), "Issues are disabled for this repo");
        assertTrue(model.state().editingText());
        assertEquals(BUG.body(), draft(model).body().text());
        assertTrue(frame(model).contains("Not created: Issues are disabled for this repo"), frame(model));
    }

    @Test
    void escWithEditsAsksFirstThenGoesBackToTheChooser() {
        AppModel model = chooser(TEMPLATES);
        model.update(Command.OPEN);
        type(model, "x");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(draft(model).discarding());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).draft().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void withoutTemplatesTheEditorOpensOnABlankIssue() {
        AppModel model = chooser(IssueTemplates.none("octocat/gh-luna"));
        assertTrue(draft(model).template().isBlank());
        assertTrue(draft(model).onTitle());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty(), "nothing to choose: Esc closes the popup");
    }

    @Test
    void unreadableTemplatesStillOfferABlankIssue() {
        AppModel model = issuesTab();
        Effect.LoadIssueTemplates load = assertInstanceOf(Effect.LoadIssueTemplates.class, model.update(Command.FORK));
        model.onIssueTemplatesFailure(load.requestId(), "HTTP 500");
        assertEquals(List.of(IssueTemplate.blank()), popup(model).choices());
        assertTrue(frame(model).contains("Cannot read the issue templates: HTTP 500"), frame(model));
    }

    @Test
    void aPasteIntoTheTitleStaysOnOneLine() {
        AppModel model = chooser(IssueTemplates.none("octocat/gh-luna"));
        model.update(new Action.Paste("first\nsecond"));
        assertEquals("first second", draft(model).title().text());
    }

    @Test
    void aClipboardThatCannotBeReadSaysSoInTheEditor() {
        AppModel model = chooser(IssueTemplates.none("octocat/gh-luna"));
        assertEquals(new Effect.ReadClipboard(false), model.update(Command.PASTE));
        model.onClipboardUnread(false);
        assertTrue(frame(model).contains("Cannot read the clipboard here"), frame(model));
        assertTrue(popup(model).writing());
    }
}

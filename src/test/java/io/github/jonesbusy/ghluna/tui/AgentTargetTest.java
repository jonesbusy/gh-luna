package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.type;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.frame;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@code :} on the pull requests and issues tabs, and its hint wherever it works. */
class AgentTargetTest {

    private static final KeyMap.Hint OFFERED = new KeyMap.Hint(":", "ask agent");

    private static final List<FileDiff> FILES =
            List.of(new FileDiff("src/App.java", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+new")));

    private static final List<Comment> COMMENTS =
            List.of(new Comment("alice", Instant.parse("2026-12-11T09:00:00Z"), "Only when empty.", false));

    private static AppModel on(Command tab) {
        AppModel model = overview();
        model.update(tab);
        return model;
    }

    private static <T extends Effect> T in(Effect effect, Class<T> type) {
        return assertInstanceOf(Effect.Batch.class, effect).effects().stream()
                .filter(type::isInstance)
                .map(type::cast)
                .findFirst()
                .orElseThrow();
    }

    /** {@code :}, up to the editor. */
    private static Effect asking(AppModel model, boolean tabs) {
        Effect effect = AgentFixtures.localAgent(model);
        Effect.FindAgents find =
                effect instanceof Effect.FindAgents alone ? alone : in(effect, Effect.FindAgents.class);
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), tabs));
        return effect;
    }

    private static void answerIssue(AppModel model, Effect asked) {
        long id = in(asked, Effect.LoadAgentIssue.class).requestId();
        model.agents().onAgentIssueHead(id, IssueFixtures.open());
        model.agents().onAgentIssueComments(id, COMMENTS);
    }

    private static void answerPull(AppModel model, Effect asked) {
        model.agents().onAgentPullHead(in(asked, Effect.LoadAgentPullHead.class).requestId(), PullFixtures.clean());
        model.agents().onAgentPullFiles(in(asked, Effect.LoadAgentPull.class).requestId(), Optional.of(FILES));
    }

    private static WorkItem selected(AppModel model) {
        return model.state().open().work().pane().flatMap(Pane::selected).orElseThrow();
    }

    private static AgentPopup.Asking editor(AppModel model) {
        return assertInstanceOf(
                AgentPopup.Asking.class, model.state().agents().popup().orElseThrow());
    }

    /** Whether the bar shows {@code :} here, checked against what the key does. */
    private static boolean works(AppModel model) {
        boolean shown = AppView.hintsFor(model.state()).stream()
                .anyMatch(hint -> hint.key().equals(":"));
        Effect effect = AgentFixtures.localAgent(model);
        boolean opened = model.state().agents().popup().isPresent();
        assertEquals(shown, opened, "the bar and the key disagree");
        assertEquals(
                opened,
                effect != Effect.NONE || model.state().agents().popup().orElse(null) instanceof AgentPopup.Destination);
        if (opened) {
            model.update(Command.CLOSE_OVERLAY);
        }
        return opened;
    }

    @Test
    void anIssueRowOpensTheSamePopupAndSendsTheSameAsTheIssue() {
        AppModel list = on(Command.TAB_ISSUES);
        Effect asked = asking(list, true);
        assertEquals(7, in(asked, Effect.LoadAgentIssue.class).number());
        answerIssue(list, asked);

        AppModel item = on(Command.TAB_ISSUES);
        item.update(Command.OPEN);
        long id = IssueFixtures.request(item);
        item.onIssueHead(id, IssueFixtures.open());
        item.onIssueComments(id, 7, COMMENTS);
        asking(item, true);

        assertTrue(editor(list).write(), "an issue is delegated first");
        assertEquals(editor(item), editor(list));
        assertTrue(frame(list, 80, 24).contains("Delegate issue #7"));
        list.update(Command.NEXT_TAB);
        item.update(Command.NEXT_TAB);
        String sent = sent(list);
        assertEquals(sent(item), sent);
        assertTrue(sent.contains("It crashes **every** time."), sent);
        assertTrue(sent.contains("Only when empty."), sent);
    }

    @Test
    void anIssueRowIsDelegatedWithItsDescription() {
        AppModel model = on(Command.TAB_ISSUES);
        answerIssue(model, asking(model, true));

        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));

        assertEquals("Issue #7", prepare.task().context());
        String sent = IssueBriefTest.launched(model, prepare).message().orElseThrow();
        assertTrue(sent.contains("It crashes **every** time."), sent);
    }

    @Test
    void aPullRequestRowOpensTheSamePopupAndSendsTheSameAsThePullRequest() {
        AppModel list = on(Command.TAB_PULLS);
        Effect asked = asking(list, true);
        assertEquals(42, in(asked, Effect.LoadAgentPullHead.class).number());
        assertEquals(42, in(asked, Effect.LoadAgentPull.class).number());
        answerPull(list, asked);

        AppModel item = on(Command.TAB_PULLS);
        item.onPullHead(PullFixtures.openedPull(item.update(Command.OPEN)), PullFixtures.clean());
        Effect fromItem = asking(item, true);
        item.agents().onAgentPullFiles(in(fromItem, Effect.LoadAgentPull.class).requestId(), Optional.of(FILES));

        assertFalse(editor(list).write(), "a pull request is summed up first");
        assertEquals(editor(item), editor(list));
        assertTrue(frame(list, 80, 24).contains("about octocat/gh-luna#42"));
        String sent = sent(list);
        assertEquals(sent(item), sent);
        assertTrue(sent.contains("Title: Add the thing"), sent);
        assertTrue(sent.contains("+new"), sent);
    }

    private static String sent(AppModel model) {
        return assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE))
                .message()
                .orElseThrow();
    }

    @Test
    void nothingIsSentBeforeTheRowIsRead() {
        AppModel issue = on(Command.TAB_ISSUES);
        long id = in(asking(issue, true), Effect.LoadAgentIssue.class).requestId();
        issue.agents().onAgentIssueHead(id, IssueFixtures.open());
        assertEquals(Effect.NONE, issue.update(Command.SAVE), "its comments are on their way");
        assertEquals(Optional.of(AgentModel.ISSUE_PENDING), editor(issue).note());
        issue.agents().onAgentIssueComments(id, List.of());
        assertInstanceOf(Effect.PrepareTask.class, issue.update(Command.SAVE));

        AppModel pull = on(Command.TAB_PULLS);
        Effect asked = asking(pull, true);
        pull.agents().onAgentPullFiles(in(asked, Effect.LoadAgentPull.class).requestId(), Optional.of(FILES));
        assertEquals(Effect.NONE, pull.update(Command.SAVE), "its description is on its way");
        assertEquals(Optional.of(AgentModel.PULL_PENDING), editor(pull).note());
    }

    @Test
    void aRowThatCouldNotBeReadNeedsAPrompt() {
        AppModel issue = on(Command.TAB_ISSUES);
        long id = in(asking(issue, true), Effect.LoadAgentIssue.class).requestId();
        issue.agents().onAgentIssueFailure(id, IssueScreen.Part.HEAD, "Not found");
        issue.agents().onAgentIssueFailure(id, IssueScreen.Part.COMMENTS, "Not found");
        assertEquals(Effect.NONE, issue.update(Command.SAVE));
        type(issue, "Fix it");
        assertInstanceOf(Effect.PrepareTask.class, issue.update(Command.SAVE));

        AppModel pull = on(Command.TAB_PULLS);
        Effect asked = asking(pull, true);
        pull.agents()
                .onAgentPullFailure(in(asked, Effect.LoadAgentPullHead.class).requestId(), "Not found");
        pull.agents().onAgentPullFiles(in(asked, Effect.LoadAgentPull.class).requestId(), Optional.empty());
        assertEquals(Effect.NONE, pull.update(Command.SAVE));
        type(pull, "What is it?");
        assertFalse(sent(pull).contains(PullBrief.MARK));
    }

    @Test
    void theQuestionStaysOnItsRowWhenARefreshMovesTheList() {
        AppModel model = overview();
        long repo = model.state().open().requestId();
        model.onPulls(repo, new Items.Ready(List.of(PullFixtures.item(41), PullFixtures.item(42))));
        model.update(Command.TAB_PULLS);
        model.update(Command.MOVE_DOWN);
        assertEquals(42, selected(model).number());
        Effect asked = asking(model, true);

        // #42 is gone from the list, so the cursor is on another one
        model.onPulls(repo, new Items.Ready(List.of(PullFixtures.item(43), PullFixtures.item(41))));
        assertFalse(selected(model).number() == 42);
        answerPull(model, asked);

        assertTrue(frame(model, 80, 24).contains("octocat/gh-luna#42"));
        assertTrue(sent(model).contains("Pull request: octocat/gh-luna#42"));
    }

    @Test
    void aLateAnswerForAnotherRowIsIgnored() {
        AppModel model = on(Command.TAB_ISSUES);
        Effect before = asking(model, true);
        model.update(Command.CLOSE_OVERLAY);
        answerIssue(model, before);
        assertTrue(model.state().agents().item().isEmpty(), "nothing waits for it");

        asking(model, true);
        answerIssue(model, before);
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertEquals(Optional.of(AgentModel.ISSUE_PENDING), editor(model).note());
    }

    @Test
    void escComesBackToTheListWithTheCursorInPlace() {
        AppModel model = overview();
        long repo = model.state().open().requestId();
        model.onPulls(
                repo, new Items.Ready(List.of(PullFixtures.item(41), PullFixtures.item(42), PullFixtures.item(43))));
        model.update(Command.TAB_PULLS);
        model.update(Command.MOVE_DOWN);
        WorkItem row = selected(model);
        asking(model, true);

        model.update(Command.CLOSE_OVERLAY);

        assertTrue(model.state().agents().popup().isEmpty());
        assertFalse(model.state().detailOpen());
        assertEquals(Section.PULLS, model.state().open().work().section());
        assertEquals(row, selected(model));
    }

    @Test
    void refusalsOfTheMomentStillShowAndReadNothing() {
        AppModel model = overview();
        for (int count = 0; count < AgentState.MAX_RUNNING; count++) {
            AgentFixtures.askedClaude(model, "Q" + count);
            model.update(Command.CLOSE_OVERLAY);
        }
        model.update(Command.TAB_ISSUES);

        assertEquals(Effect.NONE, model.update(Command.AGENT));
        assertEquals(Effect.NONE, model.update(Command.OPEN));

        assertEquals(
                Optional.of(new AgentPopup.Refused(AgentModel.TOO_MANY)),
                model.state().agents().popup());
    }

    @Test
    void theBarShowsTheKeyExactlyWhereItWorks() {
        for (Command tab : List.of(Command.TAB_OVERVIEW, Command.TAB_PULLS, Command.TAB_ISSUES)) {
            assertTrue(works(on(tab)), tab.name());
        }
        for (Command tab : List.of(Command.TAB_ACTIONS, Command.TAB_RELEASES)) {
            assertFalse(works(on(tab)), tab.name());
        }
        for (Command tab : List.of(Command.TAB_PULLS, Command.TAB_ISSUES)) {
            AppModel item = on(tab);
            item.update(Command.OPEN);
            assertTrue(works(item), "open from " + tab);
        }
        AppModel diff = on(Command.TAB_PULLS);
        diff.onPullHead(PullFixtures.openedPull(diff.update(Command.OPEN)), PullFixtures.clean());
        diff.update(Command.VIEW_DIFF);
        assertTrue(works(diff), "diff");
    }

    @Test
    void nothingWorksOverAQuestionAPopupOrTheHelp() {
        for (Command tab : List.of(Command.TAB_OVERVIEW, Command.TAB_PULLS, Command.TAB_ISSUES)) {
            for (Command over : List.of(Command.TOGGLE_HELP, Command.QUIT)) {
                AppModel model = on(tab);
                model.update(over);
                assertFalse(works(model), over + " over " + tab);
            }
        }
        for (Command tab : List.of(Command.TAB_PULLS, Command.TAB_ISSUES)) {
            AppModel closing = on(tab);
            closing.update(Command.CLOSE);
            assertTrue(closing.state().open().work().bulk().proposed().isPresent());
            assertFalse(works(closing), "proposal on " + tab);

            AppModel sorting = on(tab);
            sorting.update(Command.SORT);
            assertTrue(sorting.state().sortMenu().isPresent());
            assertFalse(works(sorting), "sort menu on " + tab);

            AppModel item = on(tab);
            Effect opened = item.update(Command.OPEN);
            if (tab == Command.TAB_PULLS) {
                item.onPullHead(PullFixtures.openedPull(opened), PullFixtures.clean());
            } else {
                item.onIssueHead(IssueFixtures.request(item), IssueFixtures.open());
            }
            item.update(Command.CLOSE);
            assertTrue(
                    item.state().open().work().detail().orElseThrow().proposed().isPresent());
            assertFalse(works(item), "proposal on an item of " + tab);
        }
    }

    @Test
    void anEmptyListAndALoadingOneHaveNothingToAskAbout() {
        AppModel model = overview();
        long repo = model.state().open().requestId();
        model.onPulls(repo, new Items.Ready(List.of()));
        model.onIssues(repo, new Items.Ready(List.of()));
        for (Command tab : List.of(Command.TAB_PULLS, Command.TAB_ISSUES)) {
            model.update(tab);
            assertFalse(works(model), tab.name());
        }
    }

    @Test
    void withoutACloneOnlyIssuesOfferCloud() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long repo = model.state().open().requestId();
        model.onPulls(repo, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(repo, new Items.Ready(List.of(IssueFixtures.item())));
        for (Command tab : List.of(Command.TAB_OVERVIEW, Command.TAB_PULLS, Command.TAB_ISSUES)) {
            model.update(tab);
            assertEquals(tab == Command.TAB_ISSUES, works(model), tab.name());
        }
        model.update(Command.OPEN);
        assertTrue(model.state().issueOpen());
        assertTrue(works(model), "issue");
    }

    @Test
    void whileAFilterIsTypedColonIsAColon() {
        AppModel model = on(Command.TAB_ISSUES);
        model.update(Command.START_FILTER);
        assertFalse(AppView.hintsFor(model.state()).contains(OFFERED));

        type(model, "is:");

        assertTrue(model.state().agents().popup().isEmpty());
        assertTrue(model.state().open().work().filter().orElseThrow().typing());
    }

    @Test
    void aNarrowBarKeepsTheKey() {
        for (Command tab : List.of(Command.TAB_OVERVIEW, Command.TAB_PULLS, Command.TAB_ISSUES)) {
            assertAll(Arrays.stream(new int[] {60, 80, 120}).mapToObj(width -> () -> {
                String shown = frame(on(tab), width, 24);
                assertTrue(shown.contains(" :  ask agent "), shown);
            }));
        }
    }

    @Test
    void theListStaysUnderThePopup() throws Exception {
        AppModel model = on(Command.TAB_ISSUES);
        answerIssue(model, asking(model, true));
        assertGolden("agent-issue-from-list-80x24.txt", model, 80, 24);
    }
}

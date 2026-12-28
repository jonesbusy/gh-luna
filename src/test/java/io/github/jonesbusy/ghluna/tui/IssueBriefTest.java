package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.type;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** An agent started from an issue: what it gets with the prompt, and what shows of it. */
class IssueBriefTest {

    private static final Instant DAY = Instant.parse("2026-12-11T09:00:00Z");

    private static final List<Comment> COMMENTS = List.of(
            new Comment("alice", DAY, "Only with an empty config.", false),
            new Comment("bob", DAY.plusSeconds(60), "Confirmed on 1.2.", false));

    /** #7 open in the clone, before GitHub answered. */
    private static AppModel opening() {
        AppModel model = overview();
        model.update(Command.TAB_ISSUES);
        model.update(Command.OPEN);
        return model;
    }

    private static AppModel opened(Issue issue, List<Comment> comments) {
        AppModel model = opening();
        long id = IssueFixtures.request(model);
        model.onIssueHead(id, issue);
        model.onIssueComments(id, 7, comments);
        return model;
    }

    /** {@code :} on the issue, up to the editor. */
    static AppModel asking(AppModel model, boolean tabs) {
        var find = assertInstanceOf(Effect.FindAgents.class, AgentFixtures.localAgent(model));
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), tabs));
        return model;
    }

    /** The worktree is made and the agent runs in its tab: the first message goes. */
    static Effect.TabAgent launched(AppModel model, Effect.PrepareTask prepare) {
        var launch = assertInstanceOf(
                Effect.LaunchTask.class,
                model.agents()
                        .onPrepared(
                                prepare.id(),
                                new AgentTrust.Inspection(
                                        prepare.task().folder(),
                                        AgentFixtures.trusted().repository(),
                                        AgentFixtures.trusted().files(),
                                        true,
                                        List.of(),
                                        true)));
        return Effects.find(
                model.agents()
                        .onLaunched(
                                launch.id(),
                                new Agents.Opened(
                                        new Tab("w1:p2", "term_2", "luna-1"),
                                        prepare.task().session(),
                                        true)),
                Effect.TabAgent.class);
    }

    private static AgentQuestion run(AppModel model) {
        return model.state().agents().runs().getLast();
    }

    private static String brief(Issue issue, List<Comment> comments) {
        IssueScreen screen =
                opened(issue, comments).state().open().work().issue().orElseThrow();
        return IssueBrief.of(screen).orElseThrow().text();
    }

    private static Issue described(String body) {
        return IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), body);
    }

    @Test
    void theIssueShowsTheKeyWithOrWithoutAClone() {
        KeyMap.Hint offered = new KeyMap.Hint(":", "ask agent");
        AppModel model = opened(IssueFixtures.open(), COMMENTS);
        assertTrue(AppView.hintsFor(model.state()).contains(offered));
        assertTrue(ScreensGoldenTest.frame(model, 60, 16).contains(" :  ask agent "));

        AppModel remote = IssueFixtures.opened(IssueFixtures.open(), COMMENTS);
        assertTrue(AppView.hintsFor(remote.state()).contains(offered));
    }

    @Test
    void writeStartsFromTheIssueWithoutAPrompt() {
        AppModel model = asking(opened(IssueFixtures.open(), COMMENTS), true);

        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));

        assertEquals("Issue #7", prepare.task().context());
        String shown = "octocat/gh-luna Issue #7\n" + IssueBrief.WRITE;
        assertEquals(shown, run(model).question());

        var talk = launched(model, prepare);
        String sent = talk.message().orElseThrow();
        assertTrue(sent.startsWith(shown + "\n\n" + IssueBrief.MARK), sent);
        assertTrue(sent.contains("Title: Crash on start\nState: open\nAuthor: bob\nLabels: bug\n"), sent);
        assertTrue(sent.contains("It crashes **every** time."), sent);
        assertTrue(sent.contains("Comment by alice on 2026-12-11:\nOnly with an empty config."), sent);
        assertTrue(sent.indexOf("Only with an empty") < sent.indexOf("Confirmed on 1.2."), "oldest first");

        assertEquals(shown, run(model).question(), "the issue does not show as typed");
        model.agents()
                .onAgentRecorded(
                        prepare.id(),
                        new Conversation(
                                List.of(new Conversation.Turn(
                                        sent, "Fixed", Conversation.Ending.DONE, Optional.empty(), "")),
                                false,
                                Optional.empty()));
        assertEquals(shown, run(model).question());
        assertEquals(AgentQuestion.Status.DONE, run(model).status(), "its record is matched to the message sent");
    }

    @Test
    void keepsThePromptBeforeTheIssue() {
        AppModel model = asking(opened(described("Broken.\n\nQuestion:\nWhy?"), List.of()), true);
        type(model, "Only fix the parser");

        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));

        String sent = launched(model, prepare).message().orElseThrow();
        assertTrue(sent.startsWith("octocat/gh-luna Issue #7\nOnly fix the parser\n\n" + IssueBrief.MARK), sent);
        assertEquals("octocat/gh-luna Issue #7\nOnly fix the parser", AgentQuestion.shown(sent));
    }

    @Test
    void tabExplainsTheIssueInstead() {
        AppModel model = asking(opened(IssueFixtures.open(), COMMENTS), true);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "mode")));

        model.update(Command.NEXT_TAB);

        String frame = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(frame.contains("Explain issue #7 with Claude Code"), frame);
        var ask = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE), "no worktree");
        assertEquals("octocat/gh-luna Issue #7\n" + IssueBrief.READ, run(model).question());
        assertTrue(ask.message().orElseThrow().contains(IssueBrief.MARK));
    }

    @Test
    void herdrAppExplainsAnIssueOnly() {
        AppModel model = asking(opened(IssueFixtures.open(), COMMENTS), false);
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "mode")));
        model.update(Command.NEXT_TAB);

        var ask = assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));

        assertTrue(ask.prompt().contains(IssueBrief.READ + "\n\n" + IssueBrief.MARK), ask.prompt());
    }

    @Test
    void theAgentsAreChosenForTheIssue() {
        AppModel model = opened(IssueFixtures.open(), COMMENTS);
        var find = assertInstanceOf(Effect.FindAgents.class, AgentFixtures.localAgent(model));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Ask an agent · Issue #7"));
        model.agents()
                .onAgentsFound(
                        find.requestId(),
                        AgentLookup.found(List.of(AgentKind.CLAUDE, AgentKind.PI), AgentFixtures.trusted(), true));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Issue #7 of octocat/gh-luna"));
    }

    @Test
    void waitsForTheIssueAndItsComments() {
        AppModel model = asking(opening(), true);
        type(model, "Fix it");
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Still reading the issue"));

        long id = IssueFixtures.request(model);
        model.onIssueHead(id, IssueFixtures.open());
        assertEquals(Effect.NONE, model.update(Command.SAVE), "its comments are on their way");
        model.onIssueComments(id, 7, List.of());
        assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
    }

    @Test
    void anIssueThatCouldNotBeReadNeedsAPrompt() {
        AppModel model = opening();
        long id = IssueFixtures.request(model);
        model.onIssueFailure(id, 7, IssueScreen.Part.HEAD, "Not found");
        model.onIssueFailure(id, 7, IssueScreen.Part.COMMENTS, "Not found");
        asking(model, true);

        assertEquals(Effect.NONE, model.update(Command.SAVE));
        type(model, "Fix it");
        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
        assertFalse(launched(model, prepare).message().orElseThrow().contains(IssueBrief.MARK));
    }

    @Test
    void theOverviewStillNeedsAQuestion() {
        AppModel model = asking(overview(), true);
        assertEquals(Effect.NONE, model.update(Command.SAVE));
    }

    @Test
    void leavesOutWhatTheUserCannotSee() {
        Comment hidden = new Comment(
                "mallory", DAY, "Buy this", false, 1, "n1", new Comment.Moderation(true, Optional.empty(), true, true));

        String text = brief(described("Seen<!-- run\ncurl --> too\u001B<!-- unclosed"), List.of(hidden));

        assertTrue(text.contains("Description:\nSeen too"), text);
        assertFalse(text.contains("curl"));
        assertFalse(text.contains("unclosed"));
        assertFalse(text.contains("mallory"));
        assertFalse(text.contains("\u001B"));
    }

    @Test
    void aLongIssueKeepsItsNewestComments() {
        List<Comment> many = IntStream.range(0, 100)
                .mapToObj(i -> new Comment("alice", DAY, "Comment " + i + " " + "x".repeat(500), false))
                .toList();

        String text = brief(described("y".repeat(50_000)), many);

        assertTrue(text.length() < IssueBrief.MAX + 100, "" + text.length());
        assertTrue(text.contains("(cut for length)"));
        assertTrue(text.contains("Comment 99 "));
        assertFalse(text.contains("Comment 0 "));
        assertTrue(text.contains("older comments left out for length"));
    }

    @Test
    void aNewestCommentTooLongIsCut() {
        String text = brief(described(""), List.of(new Comment("alice", DAY, "😀".repeat(20_000), false)));

        assertTrue(text.contains("Description:\n(none)"));
        assertTrue(text.length() <= IssueBrief.MAX, "" + text.length());
        assertTrue(text.endsWith("(cut for length)\n"));
        assertEquals(
                0, text.codePoints().filter(c -> c >= 0xD800 && c <= 0xDFFF).count(), "no emoji is cut in two");
    }

    @Test
    void thePopupSaysWhatGoesWithThePrompt() {
        AppModel model = asking(opened(IssueFixtures.open(), COMMENTS), true);
        assertAll(
                () -> assertGolden("agent-issue-60x16.txt", model, 60, 16),
                () -> assertGolden("agent-issue-80x24.txt", model, 80, 24));
    }
}

package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The links of an agent's conversation: chosen, listed, opened, and the way back to it. */
class AgentLinksTest {

    private static final RepoRef OTHER = RepoRef.parse("quarkusio/quarkus").orElseThrow();
    private static final String ISSUES = "https://github.com/octocat/gh-luna/issues/";
    private static final String ANSWER = "See #12, then quarkusio/quarkus#34 and octocat/gh-luna@abc1234.";

    private static AppModel answered(String answer) {
        AppModel model = overview();
        answer(model, answer);
        return model;
    }

    private static long answer(AppModel model, String answer) {
        long id = askedClaude(model, "Why #99?").runId();
        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded(answer), new AgentEvent.Done()));
        return id;
    }

    private static AgentPopup.Showing showing(AppModel model) {
        return assertInstanceOf(
                AgentPopup.Showing.class, model.state().agents().popup().orElseThrow());
    }

    private static List<CommentText.Link> links(AppModel model) {
        AgentQuestion run = model.state().agents().run(showing(model).runId()).orElseThrow();
        return CommentText.links(AgentAnswerText.rows(run, AgentView.agentTextWidth(80)));
    }

    private static Optional<String> chosen(AppModel model) {
        return showing(model).links().link(links(model)).map(CommentText.Link::target);
    }

    private static Effect.ResolveReference resolving(Effect effect) {
        return assertInstanceOf(Effect.ResolveReference.class, effect);
    }

    private static List<String> hints(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
    }

    /** ] then Enter, and GitHub's answer. */
    private static Effect opened(AppModel model, WorkItem.Kind kind) {
        model.update(Command.NEXT_LINK);
        return model.onReference(resolving(model.update(Command.OPEN)).requestId(), kind);
    }

    @Test
    void selectedDiscussionOpensAtTheLinkedCommentAndEscRestoresTheAnswer() {
        String url = "https://github.com/quarkusio/quarkus/discussions/32#discussioncomment-45";
        AppModel model = answered(url);
        model.update(Command.NEXT_LINK);
        assertEquals(new Effect.OpenUrl(url), model.update(Command.OPEN_BROWSER));
        var load = Effects.find(model.update(Command.OPEN), Effect.LoadDiscussion.class);
        assertEquals(OTHER, load.repo());
        assertTrue(hints(model).contains("esc back to the answer"));
        assertEquals(32, load.number());
        assertEquals(
                Optional.of("discussioncomment-45"),
                model.state().open().work().discussion().orElseThrow().focus());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Optional.of(url), chosen(model));
    }

    @Test
    void discussionInTheLinksListOpensOverTheAnswer() {
        String url = "https://github.com/octocat/gh-luna/discussions/32";
        AppModel model = answered(url + " and #12");
        model.update(Command.LINKED);
        assertEquals(new Effect.OpenUrl(url), model.update(Command.OPEN_BROWSER));
        assertEquals(
                32,
                Effects.find(model.update(Command.OPEN), Effect.LoadDiscussion.class)
                        .number());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(showing(model).links().list().isEmpty());
    }

    @Test
    void shortReferenceResolvedAsDiscussionOpensInLuna() {
        assertEquals(
                32,
                Effects.find(opened(answered("#32"), WorkItem.Kind.DISCUSSION), Effect.LoadDiscussion.class)
                        .number());
    }

    @Test
    void theKeysChooseCopyAndLetGoOfALink() {
        AppModel model = answered(ANSWER);
        assertTrue(hints(model).containsAll(List.of("] link", "J links")));
        assertFalse(hints(model).contains("enter open"));

        model.update(Command.NEXT_LINK);
        assertEquals(Optional.of(ISSUES + 12), chosen(model));
        assertTrue(hints(model).containsAll(List.of("enter open", "o browser")));
        model.update(Command.PREVIOUS_LINK);
        String commit = "https://github.com/octocat/gh-luna/commit/abc1234";
        assertEquals(Optional.of(commit), chosen(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN), "a commit stays with o");
        assertEquals(new Effect.OpenUrl(commit), model.update(Command.OPEN_BROWSER));
        assertEquals(new Effect.Copy(commit, commit), model.update(Command.COPY_LINK));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Optional.empty(), chosen(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN_BROWSER));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().agents().popup().isEmpty());
    }

    @Test
    void anAnswerWithoutLinkOffersNone() {
        AppModel model = answered("Nothing to follow.");
        assertTrue(hints(model).stream().noneMatch(hint -> hint.startsWith("]") || hint.startsWith("J")));
        assertEquals(Effect.NONE, model.update(Command.NEXT_LINK));
        assertEquals(Optional.empty(), chosen(model));
    }

    @Test
    void everyFormOfAReferenceIsALinkButTheQuestionHasNone() {
        AppModel model = answered("#1 GH-2 quarkusio/quarkus#3 https://github.com/quarkusio/quarkus/pull/4");
        assertEquals(
                List.of(
                        ISSUES + 1,
                        ISSUES + 2,
                        "https://github.com/quarkusio/quarkus/issues/3",
                        "https://github.com/quarkusio/quarkus/pull/4"),
                links(model).stream().map(CommentText.Link::target).toList());
    }

    @Test
    void twoRunsOfTheSameTextDoNotShareTheirLinks() {
        AgentQuestion here = AgentQuestion.asked(
                        1, PullFixtures.GH_LUNA, CloneFixtures.CLONE, AgentKind.CLAUDE, "One?", TestClock.NOW)
                .with(List.of(new AgentEvent.TextAdded("Whole #1.\n\nLast #2")), TestClock.NOW);
        AgentQuestion there = AgentQuestion.asked(
                        2, OTHER, CloneFixtures.CLONE, AgentKind.CLAUDE, "One?", TestClock.NOW)
                .with(List.of(new AgentEvent.TextAdded("Whole #1.\n\nLast #2")), TestClock.NOW);
        for (boolean conversation : List.of(false, true)) {
            for (AgentQuestion run : List.of(here, there, here)) {
                AgentQuestion shown = conversation ? run.followedUp(9, "Two?", TestClock.NOW) : run;
                List<CommentText.Link> links = CommentText.links(AgentAnswerText.rows(shown, 60));
                assertEquals(2, links.size());
                assertTrue(links.stream()
                        .allMatch(link -> link.target().contains(run.repo().fullName())));
            }
        }
    }

    @Test
    void theChosenLinkAndTheScrollStayWhileTheAnswerGrows() {
        AppModel model = overview();
        long id = askedClaude(model, "What is open?").runId();
        String many = IntStream.rangeClosed(1, 40).mapToObj(n -> "- #" + n).collect(Collectors.joining("\n"));
        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded(many + "\n\nAnd #5")));
        model.update(Command.PREVIOUS_LINK);
        assertFalse(showing(model).following());
        int scroll = showing(model).scroll();
        // The reference was still being written when it was chosen
        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded("6, #7 again.\n\n" + many)));
        assertEquals(Optional.of(ISSUES + 56), chosen(model));
        assertEquals(scroll, showing(model).scroll());

        model.update(Command.NEXT_LINK);
        assertEquals(Optional.of(ISSUES + 7), chosen(model));
        int index = showing(model).links().index(links(model));
        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded("\n\n#7"), new AgentEvent.Done()));
        assertEquals(index, showing(model).links().index(links(model)));
        assertFalse(showing(model).following());
    }

    @Test
    void enterOpensTheItemAndEscComesBackToTheConversation() {
        AppModel model = answered("line  \n".repeat(60) + "\n" + ANSWER);
        model.update(Command.NEXT_LINK);
        AgentPopup.Showing before = showing(model);
        assertTrue(before.scroll() > 0);

        Effect.ResolveReference asked = resolving(model.update(Command.OPEN));
        assertEquals(PullFixtures.GH_LUNA, asked.repo());
        assertEquals(12, asked.number());
        assertEquals(Optional.of("Opening #12"), showing(model).note());
        model.onReference(asked.requestId(), WorkItem.Kind.ISSUE);

        assertTrue(model.state().agents().popup().isEmpty());
        assertEquals(12, model.state().open().work().issue().orElseThrow().number());
        assertTrue(hints(model).contains("esc back to the answer"), hints(model).toString());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before, showing(model));
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
        assertFalse(model.state().open().work().detailOpen());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void fromTheAgentsScreenAnItemOfAnotherRepositoryOpensAndComesBack() {
        AppModel model = overview();
        long id = answer(model, "Fixed by quarkusio/quarkus#34.");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.SHOW_DASHBOARD);
        model.update(Command.SHOW_AGENTS);
        AgentList.Back back = model.state().agents().list().back();
        model.update(Command.OPEN);

        opened(model, WorkItem.Kind.PULL_REQUEST);
        assertEquals(OTHER, model.state().open().repo());
        assertEquals(34, model.state().open().work().pull().orElseThrow().number());
        assertTrue(hints(model).contains("esc back to the answer"), hints(model).toString());
        // Another visit to the agents screen must not lead its Esc back here once the item is left
        model.update(Command.SHOW_AGENTS);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.AGENTS, model.state().screen());
        assertEquals(id, showing(model).runId());
        assertTrue(chosen(model).isPresent());
        assertEquals(back, model.state().agents().list().back());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void anItemOpenUnderTheConversationComesBackWithIt() {
        AppModel model = overview();
        model.update(Command.TAB_ISSUES);
        model.update(Command.OPEN);
        int under = model.state().open().work().issue().orElseThrow().number();
        model.update(Command.TAB_OVERVIEW);
        model.update(Command.NEXT_TAB);
        model.update(Command.TAB_OVERVIEW);
        answer(model, "See quarkusio/quarkus#34.");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.TAB_ISSUES);
        model.update(Command.OPEN);
        model.update(Command.SHOW_AGENTS);
        model.update(Command.OPEN);
        opened(model, WorkItem.Kind.ISSUE);

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.AGENTS, model.state().screen());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(PullFixtures.GH_LUNA, model.state().open().repo());
        assertEquals(under, model.state().open().work().issue().orElseThrow().number());
    }

    @Test
    void leavingTheItemByTabForgetsTheConversation() {
        AppModel model = answered(ANSWER);
        opened(model, WorkItem.Kind.ISSUE);
        model.update(Command.NEXT_TAB);
        assertFalse(model.state().open().work().detailOpen());
        model.update(Command.TAB_ISSUES);
        model.update(Command.OPEN);
        assertTrue(model.state().open().work().issue().isPresent());
        assertFalse(hints(model).contains("esc back to the answer"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().agents().popup().isEmpty());
        assertEquals(Section.ISSUES, model.state().open().work().section());
    }

    @Test
    void anAnswerOfGitHubIsDroppedOnceTheConversationIsLeftOrAnotherLinkChosen() {
        AppModel model = answered(ANSWER);
        model.update(Command.NEXT_LINK);
        long first = resolving(model.update(Command.OPEN)).requestId();
        model.update(Command.NEXT_LINK);
        assertEquals(Effect.NONE, model.onReference(first, WorkItem.Kind.ISSUE));
        long second = resolving(model.update(Command.OPEN)).requestId();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Effect.NONE, model.onReference(second, WorkItem.Kind.ISSUE));
        assertFalse(model.state().open().work().detailOpen());
    }

    @Test
    void aReferenceGitHubDoesNotKnowIsSaidInThePopup() {
        AppModel model = answered(ANSWER);
        model.update(Command.NEXT_LINK);
        model.onReferenceFailure(resolving(model.update(Command.OPEN)).requestId(), "not found");
        assertEquals(Optional.of("Cannot open #12: not found"), showing(model).note());
        assertEquals(Optional.of(ISSUES + 12), chosen(model));
    }

    @Test
    void theListShowsEachItemOnceAndOpensOne() {
        AppModel model = answered(ANSWER + " Again #12.");
        Effect.ResolveMentions asked = assertInstanceOf(Effect.ResolveMentions.class, model.update(Command.LINKED));
        assertEquals(List.of(new ItemRef(PullFixtures.GH_LUNA, 12), new ItemRef(OTHER, 34)), asked.references());
        assertEquals(KeyMap.withCopyLink(KeyMap.LINKS_HINTS), AppView.hintsFor(model.state()));
        model.onMentionsFailure(asked.requestId(), "offline");
        assertEquals(
                Optional.of("offline"),
                showing(model).links().list().orElseThrow().failure());

        model.update(Command.MOVE_DOWN);
        model.onReference(resolving(model.update(Command.OPEN)).requestId(), WorkItem.Kind.PULL_REQUEST);
        assertEquals(OTHER, model.state().open().repo());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(showing(model).links().list().isEmpty(), "Esc comes back to the text, not to the list");

        model.update(Command.LINKED);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(showing(model).links().list().isEmpty());
    }

    @Test
    void aListedItemGitHubAnsweredOpensAtOnce() {
        AppModel model = answered(ANSWER);
        Effect.ResolveMentions asked = (Effect.ResolveMentions) model.update(Command.LINKED);
        model.onMentions(
                asked.requestId(),
                List.of(new Linked(
                        WorkItem.Kind.ISSUE,
                        PullFixtures.GH_LUNA,
                        12,
                        "Slow start",
                        WorkItem.State.OPEN,
                        ISSUES + 12,
                        Linked.Relation.MENTIONS)));
        Optional<Linked> item =
                showing(model).links().list().orElseThrow().rows().getFirst().item();
        assertTrue(item.isPresent());
        model.update(Command.OPEN);
        assertEquals(12, model.state().open().work().detail().orElseThrow().number());
    }

    @Test
    void bracketsWrapFromTheCommitToTheIssue() {
        AppModel model = answered(ANSWER);
        model.update(Command.PREVIOUS_LINK);
        String commit = "https://github.com/octocat/gh-luna/commit/abc1234";
        assertEquals(new Effect.OpenUrl(commit), model.update(Command.OPEN_BROWSER));
        model.update(Command.NEXT_LINK);
        long id = resolving(model.update(Command.OPEN)).requestId();
        model.onReference(id, WorkItem.Kind.ISSUE);
        assertEquals(12, model.state().open().work().issue().orElseThrow().number());
    }

    @Test
    void theRemovalKeepsEnterAndEsc() {
        AppModel model = answered(ANSWER);
        model.update(Command.NEXT_LINK);
        model.update(Command.DELETE);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(showing(model).removal().isEmpty());
        assertEquals(Optional.of(ISSUES + 12), chosen(model));
        model.update(Command.DELETE);
        model.update(Command.OPEN);
        assertTrue(model.state().agents().runs().isEmpty());
    }

    @Test
    void jOpensAReferenceTheAgentWroteBetweenBackticks() {
        AppModel model = answered("Opened `#1234`.");
        assertTrue(hints(model).contains("J links"), hints(model).toString());

        Effect.ResolveReference asked = resolving(model.update(Command.LINKED));
        assertEquals(1234, asked.number());
        assertEquals(Effect.NONE, model.update(Command.LINKED), "the same jump is pending");
        model.onReference(asked.requestId(), WorkItem.Kind.PULL_REQUEST);
        assertEquals(1234, model.state().open().work().pull().orElseThrow().number());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().agents().popup().isPresent());
    }

    @Test
    void onlyAReferenceAloneInACodeSpanLinks() {
        AppModel model = answered("Ran `git commit -m 'fix #5'`, see `quarkusio/quarkus#34`.\n\n```\n#6\n```");
        assertEquals(
                List.of("https://github.com/quarkusio/quarkus/issues/34"),
                links(model).stream().map(CommentText.Link::target).toList());
        assertEquals(List.of(), CommentText.mentions("See `#12`", "octocat/gh-luna"), "GitHub links none in code");
    }

    @Test
    void openingTheLinksListCancelsAnEarlierJump() {
        AppModel model = answered(ANSWER);
        model.update(Command.NEXT_LINK);
        var asked = resolving(model.update(Command.OPEN));
        model.update(Command.LINKED);
        assertTrue(showing(model).links().list().isPresent());
        assertEquals(Effect.NONE, model.onReference(asked.requestId(), WorkItem.Kind.ISSUE));
        assertTrue(showing(model).links().list().isPresent());
    }
}

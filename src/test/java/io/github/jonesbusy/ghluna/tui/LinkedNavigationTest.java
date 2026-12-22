package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.PullFixtures.linked;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import org.junit.jupiter.api.Test;

class LinkedNavigationTest {

    private static final Linked CRASH = linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN);
    private static final Linked LOOP = linked(WorkItem.Kind.ISSUE, 9, "Login loop", WorkItem.State.CLOSED);
    private static final Linked FIX = linked(WorkItem.Kind.PULL_REQUEST, 42, "Add the thing", WorkItem.State.OPEN);

    @Test
    void jOnAPullRequestWithOneIssueOpensItAndEscComesBack() {
        AppModel model = PullFixtures.linkedPull(List.of(CRASH));

        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.LINKED));

        assertEquals(7, load.number());
        assertEquals(IssueScreen.Part.all(), load.parts());
        RepoWork work = model.state().open().work();
        assertTrue(work.pull().isEmpty());
        assertEquals(Section.ISSUES, work.section());
        assertEquals(42, work.issue().orElseThrow().back().orElseThrow().number());

        Effect.LoadPull back = assertInstanceOf(Effect.LoadPull.class, model.update(Command.CLOSE_OVERLAY));

        assertEquals(42, back.number());
        assertEquals(PullScreen.Part.all(), back.parts());
        work = model.state().open().work();
        assertTrue(work.issue().isEmpty());
        assertEquals(Section.PULLS, work.section());
        assertTrue(work.pull().orElseThrow().head().isPresent(), "what was shown stays while it is read again");

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().open().work().detailOpen(), "the second Esc leaves for the pull requests tab");
    }

    @Test
    void jOnAnIssueOpensThePullRequestThatClosesIt() {
        AppModel model = IssueFixtures.linkedIssue(List.of(FIX));

        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, model.update(Command.LINKED));

        assertEquals(42, load.number());
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals(7, pull.back().orElseThrow().number());
    }

    @Test
    void severalLinksOpenAListAndEnterOpensTheOneUnderTheCursor() {
        AppModel model = PullFixtures.linkedPull(List.of(CRASH, LOOP));

        assertEquals(Effect.NONE, model.update(Command.LINKED));
        PullPopup.Links links = assertInstanceOf(
                PullPopup.Links.class, model.state().detailPopup().orElseThrow());
        assertEquals(List.of(CRASH, LOOP), links.items());

        model.update(Command.MOVE_DOWN);
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.OPEN));

        assertEquals(9, load.number());
        assertTrue(model.state().open().work().issue().orElseThrow().popup().isEmpty());
        assertTrue(
                model.state()
                        .open()
                        .work()
                        .issue()
                        .orElseThrow()
                        .back()
                        .orElseThrow()
                        .popup()
                        .isEmpty(),
                "the list does not come back with the pull request");
    }

    @Test
    void aLinkInAnotherRepositoryOpensWithItsRepositoryAndEscComesBack() {
        RepoRef other = new RepoRef("octocat", "other");
        Linked elsewhere = new Linked(
                WorkItem.Kind.ISSUE,
                other,
                3,
                "Upstream bug",
                WorkItem.State.OPEN,
                "https://github.com/octocat/other/issues/3");
        AppModel model = PullFixtures.linkedPull(List.of(elsewhere));

        assertEquals(Effect.NONE, model.update(Command.LINKED));
        assertInstanceOf(PullPopup.Links.class, model.state().detailPopup().orElseThrow());
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/other/issues/3"), model.update(Command.OPEN_BROWSER));

        Effect.Batch open = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));

        assertTrue(
                open.effects().stream()
                        .anyMatch(effect -> effect instanceof Effect.LoadIssue load
                                && load.repo().equals(other)
                                && load.number() == 3),
                open.toString());
        assertEquals(other, model.state().open().repo(), "the other repository replaces the open one");
        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertEquals(3, issue.number());
        assertTrue(issue.back().isEmpty());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to octocat/gh-luna#42")));

        Effect.Batch back = assertInstanceOf(Effect.Batch.class, model.update(Command.CLOSE_OVERLAY));

        assertEquals(PullFixtures.GH_LUNA, model.state().open().repo());
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals(42, pull.number());
        assertTrue(pull.head().isPresent(), "what was shown stays while it is read again");
        assertTrue(pull.popup().isEmpty(), "the list J showed is closed");
        assertTrue(
                back.effects().stream()
                        .anyMatch(effect -> effect instanceof Effect.LoadPull load && load.number() == 42),
                back.toString());

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().open().work().detailOpen(), "the next Esc leaves for the pull requests tab");
    }

    @Test
    void jWithoutALinkSaysSo() {
        AppModel model = PullFixtures.linkedPull(List.of());

        assertEquals(Effect.NONE, model.update(Command.LINKED));

        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals(
                "This pull request closes no issue, and no issue or pull request mentions it",
                pull.note().orElseThrow().text());
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void jBeforeGitHubAnsweredSaysItIsStillAsking() {
        AppModel model = PullFixtures.openingPull(PullFixtures.clean());

        assertEquals(Effect.NONE, model.update(Command.LINKED));

        assertEquals(
                "Still asking GitHub for the linked issues",
                model.state()
                        .open()
                        .work()
                        .pull()
                        .orElseThrow()
                        .note()
                        .orElseThrow()
                        .text());
    }

    @Test
    void tabLeavesTheWholeTrail() {
        AppModel model = PullFixtures.linkedPull(List.of(CRASH));
        model.update(Command.LINKED);

        model.update(Command.NEXT_TAB);

        assertFalse(model.state().open().work().detailOpen());
    }

    @Test
    void theStatusBarOffersJAndEscNamesWhereItGoesBack() {
        AppModel model = PullFixtures.linkedPull(List.of(CRASH));
        assertTrue(
                hints(model).contains(new KeyMap.Hint("J", "linked")),
                hints(model).toString());

        model.update(Command.LINKED);
        model.onIssueHead(IssueFixtures.request(model), IssueFixtures.open());

        assertEquals(new KeyMap.Hint("esc", "back to #42"), hints(model).getFirst());
    }

    @Test
    void noJWhenNothingIsLinked() {
        AppModel model = PullFixtures.linkedPull(List.of());
        assertFalse(
                hints(model).stream().anyMatch(hint -> hint.key().equals("J")),
                hints(model).toString());
    }

    private static List<KeyMap.Hint> hints(AppModel model) {
        return AppView.hintsFor(model.state());
    }

    @Test
    void closedLinksComeAfterTheOpenOnesInEachRelation() {
        Linked parent = relation(LOOP, Linked.Relation.PARENT);
        Linked doneChild =
                relation(linked(WorkItem.Kind.ISSUE, 11, "Done", WorkItem.State.CLOSED), Linked.Relation.SUB_ISSUE);
        Linked openChild =
                relation(linked(WorkItem.Kind.ISSUE, 12, "To do", WorkItem.State.OPEN), Linked.Relation.SUB_ISSUE);
        Linked merged = linked(WorkItem.Kind.PULL_REQUEST, 43, "Merged fix", WorkItem.State.MERGED);
        AppModel model = IssueFixtures.linkedIssue(List.of(parent, doneChild, openChild, merged, FIX));

        model.update(Command.LINKED);

        PullPopup.Links links = assertInstanceOf(
                PullPopup.Links.class, model.state().detailPopup().orElseThrow());
        assertEquals(List.of(parent, openChild, doneChild, FIX, merged), links.items());
    }

    @Test
    void aPullRequestListsTheIssuesItClosesOpenFirst() {
        AppModel model = PullFixtures.linkedPull(List.of(LOOP, CRASH));

        model.update(Command.LINKED);

        PullPopup.Links links = assertInstanceOf(
                PullPopup.Links.class, model.state().detailPopup().orElseThrow());
        assertEquals(List.of(CRASH, LOOP), links.items());
    }

    private static Linked relation(Linked item, Linked.Relation relation) {
        return new Linked(item.kind(), item.repo(), item.number(), item.title(), item.state(), item.url(), relation);
    }

    private static Linked mentioned(Linked item) {
        return new Linked(
                item.kind(),
                item.repo(),
                item.number(),
                item.title(),
                item.state(),
                item.url(),
                Linked.Relation.MENTIONS);
    }

    /** #42 with its head and reviews in, waiting for its comments and linked issues. */
    private static AppModel waitingForComments() {
        AppModel model = PullFixtures.openingPull(PullFixtures.clean());
        long id = model.state().open().work().pull().orElseThrow().loading().get(PullScreen.Part.COMMENTS);
        assertEquals(Effect.NONE, model.onPullReviews(id, 42, List.of()), "the comments are still on their way");
        return model;
    }

    /** Every part still on its way answered, so r reads the pull request again. */
    private static void answerTheRest(AppModel model, List<Linked> links) {
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        pull.loading().forEach((part, id) -> {
            switch (part) {
                case LINKED -> model.onPullLinked(id, 42, links);
                case CHECKS -> model.onPullChecks(id, 42, io.github.jonesbusy.ghluna.github.PullDetail.Checks.none());
                case EVENTS -> model.onPullEvents(id, 42, List.of());
                default -> throw new AssertionError("Still waiting for " + part);
            }
        });
    }

    private static long pullRead(AppModel model) {
        return model.state().open().work().pull().orElseThrow().loading().get(PullScreen.Part.COMMENTS);
    }

    @Test
    void jListsWhatTheConversationMentionsAfterTheLinkedIssues() {
        AppModel model = waitingForComments();
        long id = pullRead(model);
        List<io.github.jonesbusy.ghluna.github.Comment> comments = List.of(PullFixtures.comment(
                "alice", "Same as #9 and octocat/other#3, see #9; this is #42. Not `#5`.", "2026-12-01T10:00:00Z"));

        Effect.ResolveMentions resolve =
                assertInstanceOf(Effect.ResolveMentions.class, model.onPullComments(id, 42, comments));

        RepoRef other = new RepoRef("octocat", "other");
        assertEquals(
                List.of(new ItemRef(PullFixtures.GH_LUNA, 9), new ItemRef(other, 3)),
                resolve.references(),
                "each reference once, without the pull request itself or code");
        model.onPullLinked(id, 42, List.of(CRASH));
        Linked upstream = new Linked(
                WorkItem.Kind.ISSUE,
                other,
                3,
                "Upstream",
                WorkItem.State.OPEN,
                "https://github.com/octocat/other/issues/3",
                Linked.Relation.MENTIONS);
        model.onMentions(resolve.requestId(), List.of(mentioned(LOOP), upstream));

        assertEquals(Effect.NONE, model.update(Command.LINKED));

        PullPopup.Links links = assertInstanceOf(
                PullPopup.Links.class, model.state().detailPopup().orElseThrow());
        assertEquals(
                List.of("CLOSES 7", "MENTIONS 3", "MENTIONS 9"),
                links.items().stream()
                        .map(item -> item.relation() + " " + item.number())
                        .toList(),
                "the linked issue first, then the mentions, open ones first");
    }

    @Test
    void theSameConversationReadAgainAsksNothingNew() {
        AppModel model = waitingForComments();
        long id = pullRead(model);
        List<io.github.jonesbusy.ghluna.github.Comment> comments =
                List.of(PullFixtures.comment("alice", "See #9", "2026-12-01T10:00:00Z"));
        Effect.ResolveMentions resolve =
                assertInstanceOf(Effect.ResolveMentions.class, model.onPullComments(id, 42, comments));
        model.onMentions(resolve.requestId(), List.of(mentioned(LOOP)));
        answerTheRest(model, List.of());

        Effect.LoadPull reload = assertInstanceOf(Effect.LoadPull.class, model.update(Command.REFRESH));
        assertTrue(reload.parts().contains(PullScreen.Part.HEAD));
        assertEquals(Effect.NONE, model.onPullHead(reload.requestId(), PullFixtures.clean()));
        model.onPullReviews(reload.requestId(), 42, List.of());

        assertEquals(Effect.NONE, model.onPullComments(reload.requestId(), 42, comments));
        assertEquals(
                List.of(9),
                model.state().open().work().pull().orElseThrow().mentions().items().orElseThrow().stream()
                        .map(Linked::number)
                        .toList(),
                "what GitHub said stays");
    }

    @Test
    void anAnswerForAnOlderConversationIsDropped() {
        AppModel model = waitingForComments();
        long id = pullRead(model);
        Effect.ResolveMentions first = assertInstanceOf(
                Effect.ResolveMentions.class,
                model.onPullComments(id, 42, List.of(PullFixtures.comment("alice", "See #9", "2026-12-01T10:00:00Z"))));
        answerTheRest(model, List.of());
        Effect.LoadPull reload = assertInstanceOf(Effect.LoadPull.class, model.update(Command.REFRESH));
        assertTrue(reload.parts().contains(PullScreen.Part.HEAD));
        assertEquals(Effect.NONE, model.onPullHead(reload.requestId(), PullFixtures.clean()));
        model.onPullReviews(reload.requestId(), 42, List.of());
        Effect.ResolveMentions second = assertInstanceOf(
                Effect.ResolveMentions.class,
                model.onPullComments(
                        reload.requestId(),
                        42,
                        List.of(PullFixtures.comment("alice", "See #7", "2026-12-02T10:00:00Z"))));

        model.onMentions(first.requestId(), List.of(mentioned(LOOP)));

        assertTrue(model.state()
                .open()
                .work()
                .pull()
                .orElseThrow()
                .mentions()
                .items()
                .isEmpty());
        model.onMentions(second.requestId(), List.of(mentioned(CRASH)));
        assertEquals(
                7,
                model.state()
                        .open()
                        .work()
                        .pull()
                        .orElseThrow()
                        .mentions()
                        .items()
                        .orElseThrow()
                        .getFirst()
                        .number());
    }

    @Test
    void oneMentionAloneOpensWithJAndTheHintShowsIt() {
        AppModel model = waitingForComments();
        long id = pullRead(model);
        Effect.ResolveMentions resolve = assertInstanceOf(
                Effect.ResolveMentions.class,
                model.onPullComments(id, 42, List.of(PullFixtures.comment("alice", "See #9", "2026-12-01T10:00:00Z"))));
        model.onPullLinked(id, 42, List.of());
        model.onMentions(resolve.requestId(), List.of(mentioned(LOOP)));

        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("J", "linked")));
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.LINKED));
        assertEquals(9, load.number());
    }
}

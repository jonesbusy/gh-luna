package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.PullFixtures.linked;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void aLinkInAnotherRepositoryOpensOnGitHubOnly() {
        Linked elsewhere = new Linked(
                WorkItem.Kind.ISSUE,
                new RepoRef("octocat", "other"),
                3,
                "Upstream bug",
                WorkItem.State.OPEN,
                "https://github.com/octocat/other/issues/3");
        AppModel model = PullFixtures.linkedPull(List.of(elsewhere));

        assertEquals(Effect.NONE, model.update(Command.LINKED));
        assertInstanceOf(PullPopup.Links.class, model.state().detailPopup().orElseThrow());
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/other/issues/3"), model.update(Command.OPEN_BROWSER));

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertTrue(pull.popup().isEmpty());
        assertTrue(
                pull.note().orElseThrow().text().startsWith("octocat/other#3 is in another repository"),
                pull.note().toString());
    }

    @Test
    void jWithoutALinkSaysSo() {
        AppModel model = PullFixtures.linkedPull(List.of());

        assertEquals(Effect.NONE, model.update(Command.LINKED));

        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals(
                "This pull request closes no issue", pull.note().orElseThrow().text());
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
}

package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * K on an issue: its parent, sub-issues and dependencies, each removed with Delete, and new ones added with a. On a
 * pull request, the issues it closes.
 */
class RelationsTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    static final Linked PARENT = relation(31, "Better repository screen", Linked.Relation.PARENT);
    static final Linked BLOCKER = relation(12, "Read the config first", Linked.Relation.BLOCKED_BY);

    static Linked relation(int number, String title, Linked.Relation relation) {
        Linked item = PullFixtures.linked(WorkItem.Kind.ISSUE, number, title, WorkItem.State.OPEN);
        return new Linked(item.kind(), item.repo(), item.number(), item.title(), item.state(), item.url(), relation);
    }

    static WorkItem issue(int number, String title) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                PullFixtures.GH_LUNA,
                number,
                title,
                "bob",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/" + number);
    }

    /** #7 opened from an issues tab that also lists #12, #15 and #31, with {@code links} linked to it. */
    static AppModel issueWith(List<Linked> links) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(
                id,
                new Items.Ready(List.of(
                        IssueFixtures.item(),
                        issue(12, "Read the config first"),
                        issue(15, "Ship 1.0"),
                        issue(31, "Better repository screen"))));
        model.update(Command.TAB_ISSUES);
        model.update(Command.OPEN);
        long request = IssueFixtures.request(model);
        model.onIssueHead(request, IssueFixtures.open());
        model.onIssueComments(request, 7, List.of());
        model.onIssueLinked(request, 7, links);
        model.onIssueEvents(request, 7, List.of());
        return model;
    }

    private static PullPopup.Relations popup(AppModel model) {
        return (PullPopup.Relations) model.state().detailPopup().orElseThrow();
    }

    private static IssueScreen screen(AppModel model) {
        return model.state().open().work().issue().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void kListsTheRelationshipsButNotTheClosingPullRequests() {
        AppModel model = issueWith(List.of(
                PARENT,
                BLOCKER,
                PullFixtures.linked(WorkItem.Kind.PULL_REQUEST, 42, "Add the thing", WorkItem.State.MERGED)));
        assertEquals(Effect.NONE, model.update(Command.RELATIONS));
        assertEquals(
                List.of(PARENT, BLOCKER), PullPopup.Relations.rows(screen(model).linked()));
        assertFalse(model.state().editingText(), "the list takes keys, not text");
        String frame = frame(model);
        assertTrue(frame.contains("Relationships of #7"), frame);
        assertTrue(frame.contains("blocked by #12"), frame);
        assertFalse(frame.contains("closed by"), frame);
    }

    @Test
    void kWaitsForTheLinkedIssues() {
        AppModel model = IssueFixtures.opening();
        model.onIssueHead(IssueFixtures.request(model), IssueFixtures.open());
        model.update(Command.RELATIONS);
        assertTrue(model.state().detailPopup().isEmpty());
        assertEquals(
                "Still asking GitHub for the linked issues",
                screen(model).note().orElseThrow().text());
    }

    private static PullScreen pull(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    @Test
    void kOnAPullRequestListsTheIssuesItClosesButNotTheMentions() {
        Linked closes = PullFixtures.linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN);
        Linked mentioned = relation(9, "Some talk", Linked.Relation.MENTIONED_IN);
        AppModel model = PullFixtures.linkedPull(List.of(closes, mentioned));
        assertEquals(Effect.NONE, model.update(Command.RELATIONS));
        assertEquals(List.of(closes), PullPopup.Relations.rows(pull(model).linked()));
        String frame = frame(model);
        assertTrue(frame.contains("Issues #42 closes"), frame);
        assertTrue(frame.contains("closes"), frame);
        assertTrue(frame.contains("#7"), frame);
        assertFalse(frame.contains("#9"), frame);
    }

    @Test
    void aOnAPullRequestLinksAnIssueItCloses() {
        AppModel model = PullFixtures.linkedPull(List.of());
        model.update(Command.RELATIONS);
        assertTrue(frame(model).contains("Closes no issue yet"), frame(model));
        model.update(Command.APPROVE);
        PullPopup.Relations.Add add = popup(model).add().orElseThrow();
        assertEquals(Linked.Relation.CLOSES, add.relation());
        model.update(Command.NEXT_TAB);
        assertEquals(
                Linked.Relation.CLOSES,
                popup(model).add().orElseThrow().relation(),
                "Tab picks nothing on a pull request");
        assertEquals(KeyMap.CLOSING_ADD_HINTS, AppView.hintsFor(model.state()));

        type(model, "12");
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.RELATE), pull(model).proposed());
        assertTrue(frame(model).contains("Link #12 to #42? Merging #42 closes it."), frame(model));

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.RELATE, run.operation());
        PullChange.Relate change =
                assertInstanceOf(PullChange.Relate.class, run.change().orElseThrow());
        assertTrue(change.add());
        assertEquals(Linked.Relation.CLOSES, change.other().relation());
        assertEquals(12, change.other().number());

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.RELATE, 42, true, "Linked #12 to #42"));
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(Set.of(PullScreen.Part.LINKED), load.parts());
        assertEquals(Optional.empty(), popup(model).change());
        assertTrue(popup(model).add().isEmpty(), "back on the list, which shows the issue once read again");
    }

    @Test
    void deleteOnAPullRequestProposesUnlinkingTheIssue() {
        Linked closes = PullFixtures.linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN);
        AppModel model = PullFixtures.linkedPull(List.of(closes));
        model.update(Command.RELATIONS);
        model.update(Command.DELETE);
        assertTrue(frame(model).contains("Unlink #7 from #42?"), frame(model));
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        PullChange.Relate change =
                assertInstanceOf(PullChange.Relate.class, run.change().orElseThrow());
        assertFalse(change.add());
        assertEquals(closes, change.other());

        model.onPullActionDone(new PullActionResult(
                run.requestId(),
                PullOperation.RELATE,
                42,
                false,
                "#7 is linked by a keyword in the description of #42: edit the description to unlink it"));
        assertEquals(Optional.empty(), popup(model).change(), "a refusal leaves the list without the change");
        assertTrue(pull(model).proposed().isEmpty());
    }

    @Test
    void deleteProposesRemovingTheRowAndEnterSendsIt() {
        AppModel model = issueWith(List.of(PARENT, BLOCKER));
        model.update(Command.RELATIONS);
        model.update(Command.MOVE_DOWN);
        model.update(Command.DELETE);
        assertEquals(Optional.of(PullOperation.RELATE), screen(model).proposed());
        assertTrue(frame(model).contains("Mark #7 as no longer blocked by #12?"), frame(model));

        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.RELATE, run.operation());
        PullChange.Relate change =
                assertInstanceOf(PullChange.Relate.class, run.change().orElseThrow());
        assertFalse(change.add());
        assertEquals(BLOCKER, change.other());
    }

    @Test
    void escInTheConfirmationGoesBackToTheList() {
        AppModel model = issueWith(List.of(PARENT));
        model.update(Command.RELATIONS);
        model.update(Command.DELETE);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(screen(model).proposed().isEmpty());
        assertInstanceOf(PullPopup.Relations.class, model.state().detailPopup().orElseThrow());
    }

    @Test
    void aOffersTheIssuesOfTheTabAndTypingFiltersThem() {
        AppModel model = issueWith(List.of(BLOCKER));
        model.update(Command.RELATIONS);
        model.update(Command.APPROVE);
        assertTrue(model.state().editingText(), "the add form takes text");
        PullPopup.Relations.Add add = popup(model).add().orElseThrow();
        assertEquals(Linked.Relation.SUB_ISSUE, add.relation());
        List<Linked> offered = add.candidates(
                PullFixtures.GH_LUNA, 7, model.state().open().work().issues().allRows(), List.of(BLOCKER));
        assertEquals(List.of(12, 15, 31), offered.stream().map(Linked::number).toList(), "never #7 itself");

        type(model, "ship");
        add = popup(model).add().orElseThrow();
        offered = add.candidates(
                PullFixtures.GH_LUNA, 7, model.state().open().work().issues().allRows(), List.of(BLOCKER));
        assertEquals(List.of(15), offered.stream().map(Linked::number).toList());
        assertTrue(frame(model).contains("#15 Ship 1.0"), frame(model));
    }

    @Test
    void anIssueAlreadyRelatedThatWayIsNotOfferedAgain() {
        AppModel model = issueWith(List.of(BLOCKER));
        model.update(Command.RELATIONS);
        model.update(Command.APPROVE);
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        PullPopup.Relations.Add add = popup(model).add().orElseThrow();
        assertEquals(Linked.Relation.BLOCKED_BY, add.relation());
        List<Linked> offered = add.candidates(
                PullFixtures.GH_LUNA, 7, model.state().open().work().issues().allRows(), List.of(BLOCKER));
        assertEquals(List.of(15, 31), offered.stream().map(Linked::number).toList());
    }

    @Test
    void aTypedReferenceInAnotherRepositoryIsOfferedFirst() {
        AppModel model = issueWith(List.of());
        model.update(Command.RELATIONS);
        model.update(Command.APPROVE);
        type(model, "octocat/roadmap#2");
        PullPopup.Relations.Add add = popup(model).add().orElseThrow();
        List<Linked> offered = add.candidates(
                PullFixtures.GH_LUNA, 7, model.state().open().work().issues().allRows(), List.of());
        assertEquals(new RepoRef("octocat", "roadmap"), offered.getFirst().repo());
        assertEquals(2, offered.getFirst().number());
    }

    @Test
    void enterProposesTheIssueUnderTheCursorWithTheRelationChosen() {
        AppModel model = issueWith(List.of());
        model.update(Command.RELATIONS);
        model.update(Command.APPROVE);
        model.update(Command.PREVIOUS_TAB);
        model.update(Command.PREVIOUS_TAB);
        type(model, "15");
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.RELATE), screen(model).proposed());
        assertTrue(frame(model).contains("Mark #7 as blocking #15?"), frame(model));

        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        PullChange.Relate change =
                assertInstanceOf(PullChange.Relate.class, run.change().orElseThrow());
        assertTrue(change.add());
        assertEquals(Linked.Relation.BLOCKING, change.other().relation());
        assertEquals(15, change.other().number());
    }

    @Test
    void aNewParentNamesTheOneItReplaces() {
        AppModel model = issueWith(List.of(PARENT));
        model.update(Command.RELATIONS);
        model.update(Command.APPROVE);
        model.update(Command.NEXT_TAB);
        type(model, "#15");
        model.update(Command.OPEN);
        String frame = frame(model);
        assertTrue(frame.contains("Make #15 the parent of #7? It leaves its"), frame);
        assertTrue(frame.contains("parent #31."), frame);
    }

    @Test
    void theListStaysOpenAndOnlyTheLinkedIssuesAreReadAgain() {
        AppModel model = issueWith(List.of(PARENT));
        model.update(Command.RELATIONS);
        model.update(Command.DELETE);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));

        Effect after = model.onIssueActionDone(
                new PullActionResult(run.requestId(), PullOperation.RELATE, 7, true, "Removed #7 from its parent #31"));

        assertInstanceOf(PullPopup.Relations.class, model.state().detailPopup().orElseThrow());
        assertEquals(
                "Removed #7 from its parent #31",
                screen(model).note().orElseThrow().text());
        Effect.LoadIssue load = assertInstanceOf(
                Effect.LoadIssue.class,
                assertInstanceOf(Effect.Batch.class, after).effects().getFirst());
        assertEquals(Set.of(IssueScreen.Part.LINKED), load.parts());
    }

    @Test
    void enterOnARowOpensItsIssue() {
        AppModel model = issueWith(List.of(PARENT));
        model.update(Command.RELATIONS);
        model.update(Command.OPEN);
        assertEquals(31, screen(model).number());
    }

    @Test
    void xAfterNotPlannedAsksForTheOriginalOfADuplicate() {
        AppModel model = issueWith(List.of());
        model.update(Command.CLOSE);
        assertEquals(Optional.of(PullOperation.CLOSE), screen(model).proposed());
        model.update(Command.CLOSE);
        assertEquals(Optional.of(PullOperation.CLOSE_NOT_PLANNED), screen(model).proposed());
        assertTrue(frame(model).contains("duplicate"), frame(model));

        model.update(Command.CLOSE);
        assertEquals(Optional.empty(), screen(model).proposed());
        assertEquals(
                Linked.Relation.DUPLICATE_OF, popup(model).add().orElseThrow().relation());

        type(model, "15");
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.RELATE), screen(model).proposed());
        assertTrue(frame(model).contains("Close #7 as a duplicate of #15?"), frame(model));
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        PullChange.Relate change =
                assertInstanceOf(PullChange.Relate.class, run.change().orElseThrow());
        assertEquals(Linked.Relation.DUPLICATE_OF, change.other().relation());
        assertEquals(15, change.other().number());
    }

    @Test
    void aDuplicateReadsTheIssueAgainSinceItIsClosed() {
        AppModel model = issueWith(List.of());
        model.update(Command.RELATIONS);
        model.update(Command.APPROVE);
        model.update(Command.PREVIOUS_TAB);
        type(model, "15");
        model.update(Command.OPEN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));

        Effect after = model.onIssueActionDone(new PullActionResult(
                run.requestId(), PullOperation.RELATE, 7, true, "Closed #7 as a duplicate of #15"));

        Effect.LoadIssue load = assertInstanceOf(
                Effect.LoadIssue.class,
                assertInstanceOf(Effect.Batch.class, after).effects().getFirst());
        assertEquals(Set.of(IssueScreen.Part.HEAD, IssueScreen.Part.EVENTS, IssueScreen.Part.LINKED), load.parts());
        assertEquals(Optional.empty(), popup(model).change());
    }

    @Test
    void aClosedIssueIsNotClosedAgainAsADuplicate() {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.CLOSED, "completed", List.of(), List.of(), ""), List.of());
        model.update(Command.RELATIONS);
        model.update(Command.APPROVE);
        model.update(Command.PREVIOUS_TAB);
        type(model, "15");
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Optional.empty(), screen(model).proposed());
        assertEquals(
                "#7 is already closed: reopen it first",
                screen(model).note().orElseThrow().text());
    }

    @Test
    void theIssueScreenNamesTheOriginalOfADuplicate() {
        AppModel model = issueWith(List.of(relation(15, "Ship 1.0", Linked.Relation.DUPLICATE_OF)));
        String frame = frame(model);
        assertTrue(frame.contains("Duplicate"), frame);
        assertTrue(frame.contains("#15 Ship 1.0"), frame);
    }

    @Test
    void anIssueIsOfferedOnceAmongThousands() {
        List<WorkItem> issues = IntStream.rangeClosed(1, 20_000)
                .mapToObj(number -> issue(number, "Crash"))
                .toList();
        PullPopup.Relations.Add add =
                new PullPopup.Relations.Add(Linked.Relation.SUB_ISSUE, PullPopup.Title.of("#15"), 0);
        List<Linked> known = List.of(relation(150, "Crash", Linked.Relation.SUB_ISSUE));

        List<Integer> offered = add.candidates(PullFixtures.GH_LUNA, 151, issues, known).stream()
                .map(Linked::number)
                .toList();
        assertEquals(List.of(15, 152, 153), offered.subList(0, 3));
        assertEquals(offered.size(), Set.copyOf(offered).size());

        PullPopup.Relations.Add any = new PullPopup.Relations.Add(Linked.Relation.SUB_ISSUE, PullPopup.Title.of(""), 0);
        assertTimeoutPreemptively(
                Duration.ofSeconds(5),
                () -> assertEquals(
                        19_998,
                        any.candidates(PullFixtures.GH_LUNA, 151, issues, known).size()));
    }
}

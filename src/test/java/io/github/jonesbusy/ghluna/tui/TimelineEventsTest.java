package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.TimelineEvent;
import io.github.jonesbusy.ghluna.github.TimelineEvent.Kind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The timeline's events between the comments: read with the item, placed by time, never under the cursor. */
class TimelineEventsTest {

    private static final List<Comment> COMMENTS = List.of(
            PullFixtures.comment("carol", "Fixed on main, please check.", "2026-12-11T15:00:00Z"),
            PullFixtures.comment("alice", "Same here on Linux.", "2026-12-10T14:00:00Z"));

    /** Newest first, as the client gives them: one after each comment, one between them, one before both. */
    private static final List<TimelineEvent> EVENTS = List.of(
            event(Kind.CLOSE, "2026-12-11T16:00:00Z", "carol", "closed this as completed"),
            event(Kind.REFERENCE, "2026-12-11T14:00:00Z", "carol", "referenced this in commit 0123abc"),
            event(Kind.ASSIGN, "2026-12-11T09:00:00Z", "bob", "assigned carol"),
            event(Kind.LABEL, "2026-12-10T13:30:00Z", "bob", "labelled bug, crash"));

    private static TimelineEvent event(Kind kind, String at, String actor, String words) {
        return new TimelineEvent(kind, Instant.parse(at), actor, words);
    }

    private static AppModel withEvents() {
        AppModel model = IssueFixtures.opening();
        long id = IssueFixtures.request(model);
        model.onIssueHead(id, IssueFixtures.open());
        model.onIssueComments(id, 7, COMMENTS);
        model.onIssueLinked(id, 7, List.of());
        model.onIssueEvents(id, 7, EVENTS);
        return model;
    }

    private static IssueScreen issue(AppModel model) {
        return model.state().open().work().issue().orElseThrow();
    }

    @Test
    void openingAnIssueOrAPullRequestReadsItsTimeline() {
        AppModel model = IssueFixtures.opening();
        IssueScreen issue = issue(model);
        assertTrue(issue.loading(IssueScreen.Part.EVENTS));

        AppModel pull = PullFixtures.openingPull(PullFixtures.clean());
        assertTrue(pull.state().open().work().pull().orElseThrow().loading(PullScreen.Part.EVENTS));
    }

    @Test
    void eachEventGoesBetweenTheCommentsItHappenedBetween() {
        IssueScreen issue = issue(withEvents());
        List<Comment> rows = issue.conversation();

        assertEquals(List.of(), TimelineText.above(issue, rows, 0), "nothing above the description");
        assertEquals(List.of(EVENTS.get(0)), TimelineText.above(issue, rows, 1), "after the newest comment");
        assertEquals(EVENTS.subList(1, 3), TimelineText.above(issue, rows, 2), "between the two comments");
        assertEquals(List.of(EVENTS.get(3)), TimelineText.below(issue, rows), "before the oldest comment");
    }

    @Test
    void theCursorMovesOverTheCommentsOnly() {
        AppModel model = withEvents();
        assertEquals(3, issue(model).conversation().size());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(2, issue(model).clampedCursor(), "the last comment, not an event");
    }

    @Test
    void anAnswerForAnOlderReadIsDropped() {
        AppModel model = IssueFixtures.opening();
        long old = IssueFixtures.request(model);
        model.onIssueHead(old, IssueFixtures.open());
        model.onIssueComments(old, 7, COMMENTS);
        model.onIssueLinked(old, 7, List.of());
        model.onIssueEvents(old, 7, List.of());
        Effect.LoadIssue reload = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.REFRESH));
        assertTrue(reload.parts().contains(IssueScreen.Part.EVENTS));

        model.onIssueEvents(old, 7, EVENTS);
        assertEquals(List.of(), issue(model).events().orElseThrow(), "the older read's answer is ignored");
        model.onIssueEvents(reload.requestId(), 7, EVENTS);
        assertEquals(EVENTS, issue(model).events().orElseThrow());
    }

    @Test
    void aPullRequestReadsItsTimelineAgainWithItsHead() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadPull reload = assertInstanceOf(Effect.LoadPull.class, model.update(Command.REFRESH));
        assertTrue(reload.parts().contains(PullScreen.Part.EVENTS));
        model.onPullEvents(reload.requestId(), 42, EVENTS);
        assertEquals(
                EVENTS,
                model.state().open().work().pull().orElseThrow().events().orElseThrow());
    }

    /**
     * The changes that add no line to the timeline of the item they are made on. A new operation is not in it: it must
     * read the timeline again, or be added here for a reason.
     */
    private static final Set<PullOperation> WITHOUT_EVENT = EnumSet.of(
            PullOperation.COMMENT,
            PullOperation.EDIT_COMMENT,
            PullOperation.HIDE_COMMENT,
            PullOperation.UNHIDE_COMMENT,
            PullOperation.DELETE_COMMENT,
            // Timeline.single leaves out links, sub-issues and dependencies. A duplicate closes the issue:
            // RelationsTest
            PullOperation.RELATE,
            // A transfer leaves the source issue screen. The old number no longer has a timeline.
            PullOperation.TRANSFER,
            // Timeline.single leaves out links, and a switch changes the clone only: LinkedBranchTest
            PullOperation.LINK_BRANCH,
            PullOperation.SWITCH_BRANCH,
            // Runs and checks are not in the timeline
            PullOperation.APPROVE_RUNS,
            PullOperation.RERUN_CHECK);

    @ParameterizedTest
    @EnumSource(PullOperation.class)
    void everyChangeOfAPullRequestReadsTheTimelineItAddsTo(PullOperation operation) {
        // Only an issue is pinned
        assumeFalse(WITHOUT_EVENT.contains(operation) || operation.pins());
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.ASSIGN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        Effect after = model.onPullActionDone(new PullActionResult(run.requestId(), operation, 42, true, "Done"));

        assertTrue(
                flat(after)
                        .anyMatch(effect -> effect instanceof Effect.LoadPull load
                                && load.parts().contains(PullScreen.Part.EVENTS)),
                () -> operation + " leaves the timeline as it was until r: " + after);
    }

    @ParameterizedTest
    @EnumSource(PullOperation.class)
    void everyChangeOfAnIssueReadsTheTimelineItAddsTo(PullOperation operation) {
        assumeFalse(WITHOUT_EVENT.contains(operation));
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.ASSIGN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));

        Effect after = model.onIssueActionDone(new PullActionResult(run.requestId(), operation, 7, true, "Done"));

        assertTrue(
                flat(after)
                        .anyMatch(effect -> effect instanceof Effect.LoadIssue load
                                && load.parts().contains(IssueScreen.Part.EVENTS)),
                () -> operation + " leaves the timeline as it was until r: " + after);
    }

    private static Stream<Effect> flat(Effect effect) {
        return effect instanceof Effect.Batch batch
                ? batch.effects().stream().flatMap(TimelineEventsTest::flat)
                : Stream.of(effect);
    }

    @Test
    void aTimelineThatCannotBeReadIsSaidAndTheCommentsStay() throws IOException {
        AppModel model = IssueFixtures.opening();
        long id = IssueFixtures.request(model);
        model.onIssueHead(id, IssueFixtures.open());
        model.onIssueComments(id, 7, COMMENTS);
        model.onIssueLinked(id, 7, List.of());
        model.onIssueFailure(id, 7, IssueScreen.Part.EVENTS, "Server Error");

        assertEquals(2, issue(model).comments().orElseThrow().size());
        String frame = Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", Clock.fixed(TestClock.NOW, ZoneOffset.UTC))
                        .render(model.state(), 80, 30),
                80,
                30));
        assertTrue(frame.contains("Cannot read the timeline: Server Error"), frame);
    }

    @Test
    void issueWithEventsBetweenComments80x30() throws IOException {
        ScreensGoldenTest.assertGolden("issue-timeline-80x30.txt", withEvents(), 80, 30);
    }
}

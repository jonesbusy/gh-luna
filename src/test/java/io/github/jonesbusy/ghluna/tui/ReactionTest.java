package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Reaction;
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * On a pull request or an issue, + opens the reaction popup on the description or the comment under the cursor. Space
 * ticks reactions, Enter proposes what changed, and a second Enter confirms.
 */
class ReactionTest {

    private static final Comment DAVE = new Comment(
            "dave", Instant.parse("2026-12-12T09:00:00Z"), "Looks good", false, 11, "IC_a", Comment.Moderation.UNKNOWN);

    private static AppModel pullWith(Comment comment) {
        return PullFixtures.openPull(PullFixtures.withComments(PullFixtures.clean(), List.of(comment), List.of()));
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static PullPopup.React popup(AppModel model) {
        return (PullPopup.React) model.state().detailPopup().orElseThrow();
    }

    private static Reactions some(String id, Set<Reaction> mine) {
        return new Reactions(id, Map.of(Reaction.THUMBS_UP, 2, Reaction.HEART, 1), mine, true);
    }

    @Test
    void plusOnTheDescriptionReadsItsReactions() {
        AppModel model = pullWith(DAVE);
        Effect.LoadReactions load = assertInstanceOf(Effect.LoadReactions.class, model.update(Command.REACT));
        assertEquals(42, load.number());
        assertEquals(Optional.empty(), load.commentNodeId());
        assertTrue(popup(model).description());
        assertTrue(popup(model).reactions().isEmpty(), "the popup waits for GitHub");
    }

    @Test
    void plusOnACommentReadsTheCommentsReactions() {
        AppModel model = pullWith(DAVE);
        model.update(Command.MOVE_DOWN);
        Effect.LoadReactions load = assertInstanceOf(Effect.LoadReactions.class, model.update(Command.REACT));
        assertEquals(Optional.of("IC_a"), load.commentNodeId());
        assertEquals("dave's comment", popup(model).target());
    }

    @Test
    void theUsersOwnReactionsArriveTicked() {
        AppModel model = pullWith(DAVE);
        Effect.LoadReactions load = (Effect.LoadReactions) model.update(Command.REACT);
        model.onReactions(load.requestId(), some("PR_x", Set.of(Reaction.HEART)));
        assertEquals(Set.of(Reaction.HEART), popup(model).chosen());
    }

    @Test
    void anAnswerForAnEarlierPopupIsDropped() {
        AppModel model = pullWith(DAVE);
        Effect.LoadReactions first = (Effect.LoadReactions) model.update(Command.REACT);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.REACT);
        model.onReactions(first.requestId(), some("PR_x", Set.of(Reaction.HEART)));
        assertTrue(popup(model).reactions().isEmpty());
    }

    @Test
    void enterWithNothingTickedProposesTheReactionUnderTheCursor() {
        AppModel model = pullWith(DAVE);
        model.update(Command.MOVE_DOWN);
        Effect.LoadReactions load = (Effect.LoadReactions) model.update(Command.REACT);
        model.onReactions(load.requestId(), some("IC_a", Set.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.REACT), detail(model).proposed());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(
                Optional.of(new PullChange.Reactions("IC_a", "dave's comment", List.of(Reaction.HOORAY), List.of())),
                run.change());
        // The description, the comments and the reviews are read again, so the new reactions show under them
        Effect.LoadPull reload = assertInstanceOf(
                Effect.LoadPull.class,
                model.onPullActionDone(new PullActionResult(run.requestId(), PullOperation.REACT, 42, true, "Done")));
        assertEquals(
                EnumSet.of(
                        PullScreen.Part.HEAD,
                        PullScreen.Part.EVENTS,
                        PullScreen.Part.COMMENTS,
                        PullScreen.Part.REVIEWS),
                reload.parts());
    }

    @Test
    void spaceTicksAndUnticksThenEnterProposesBoth() {
        AppModel model = pullWith(DAVE);
        Effect.LoadReactions load = (Effect.LoadReactions) model.update(Command.REACT);
        model.onReactions(load.requestId(), some("PR_x", Set.of(Reaction.HEART)));
        model.update(Command.MARK);
        model.update(Command.END);
        model.update(Command.MOVE_UP);
        model.update(Command.MOVE_UP);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(new PullChange.Reactions(
                        "PR_x", "the description", List.of(Reaction.THUMBS_UP), List.of(Reaction.HEART))),
                detail(model).change());
        assertEquals(
                "On the description on #42, add 👍 thumbs up and remove ❤ heart?",
                PullPlan.question(42, detail(model).change().orElseThrow()));
    }

    @Test
    void escOnTheProposalGoesBackToThePopup() {
        AppModel model = pullWith(DAVE);
        Effect.LoadReactions load = (Effect.LoadReactions) model.update(Command.REACT);
        model.onReactions(load.requestId(), some("PR_x", Set.of()));
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(Set.of(Reaction.THUMBS_UP), popup(model).chosen());
    }

    @Test
    void aLockedConversationTicksNothing() {
        AppModel model = pullWith(DAVE);
        Effect.LoadReactions load = (Effect.LoadReactions) model.update(Command.REACT);
        model.onReactions(load.requestId(), new Reactions("PR_x", Map.of(), Set.of(), false));
        model.update(Command.MARK);
        assertEquals(Set.of(), popup(model).chosen());
        model.update(Command.OPEN);
        assertTrue(detail(model).popup().isEmpty());
        assertTrue(detail(model).proposed().isEmpty());
    }

    @Test
    void aFailedReadIsShownInThePopup() {
        AppModel model = pullWith(DAVE);
        Effect.LoadReactions load = (Effect.LoadReactions) model.update(Command.REACT);
        model.onReactionsFailure(load.requestId(), "Not Found");
        assertEquals(
                Optional.of("Cannot read the reactions: Not Found"),
                popup(model).failure());
    }

    @Test
    void plusInTheReaderReactsToTheCommentOnScreen() {
        AppModel model = pullWith(DAVE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(model.state().reader().isPresent());
        Effect.LoadReactions load = assertInstanceOf(Effect.LoadReactions.class, model.update(Command.REACT));
        assertTrue(model.state().reader().isEmpty());
        assertEquals(Optional.of("IC_a"), load.commentNodeId());
    }

    @Test
    void anIssueDescriptionGetsAReactionTheSameWay() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of(DAVE));
        Effect.LoadReactions load = assertInstanceOf(Effect.LoadReactions.class, model.update(Command.REACT));
        assertEquals(7, load.number());
        model.onReactions(load.requestId(), some("I_x", Set.of()));
        model.update(Command.OPEN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.REACT, run.operation());
        Effect.LoadIssue reload = assertInstanceOf(
                Effect.LoadIssue.class,
                model.onIssueActionDone(new PullActionResult(run.requestId(), PullOperation.REACT, 7, true, "Done")));
        assertEquals(
                EnumSet.of(IssueScreen.Part.HEAD, IssueScreen.Part.EVENTS, IssueScreen.Part.COMMENTS), reload.parts());
    }

    @Test
    void aCommentWithoutAnIdIsRefused() {
        AppModel model = pullWith(new Comment("dave", Instant.parse("2026-12-12T09:00:00Z"), "Hi", false));
        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.REACT));
        assertEquals(
                "GitHub gave no id for this comment: refresh with r",
                detail(model).note().orElseThrow().text());
    }
}

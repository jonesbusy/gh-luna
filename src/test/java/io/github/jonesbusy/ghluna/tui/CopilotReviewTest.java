package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.CopilotEffort;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.Review;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * On a pull request, g opens the Copilot popup: how often Copilot has reviewed it, then one row per effort. A review
 * uses Copilot credits, so Enter on a row only proposes it and a second Enter sends it.
 */
class CopilotReviewTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final Review COPILOT =
            new Review("copilot-pull-request-reviewer[bot]", "COMMENTED", Instant.parse("2026-12-10T13:00:00Z"));

    private static AppModel pullWith(PullRequest pull, List<Review> reviews) {
        return PullFixtures.openPull(PullFixtures.withComments(pull, List.of(), reviews));
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static PullPopup.Copilot popup(AppModel model) {
        return (PullPopup.Copilot) model.state().detailPopup().orElseThrow();
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void gOpensThePopupOnAPullRequestNeverReviewedByCopilot() {
        AppModel model = pullWith(PullFixtures.clean(), List.of(PullFixtures.review("bob", "APPROVED")));
        model.update(Command.COPILOT);
        assertEquals(0, popup(model).earlier());
        assertEquals(List.of(CopilotEffort.values()), popup(model).choices());
        String frame = frame(model);
        assertTrue(frame.contains("Copilot has not reviewed it yet"), frame);
        assertTrue(frame.contains("Each review uses Copilot credits"), frame);
        assertTrue(frame.contains("Balanced: effort and depth"), frame);
    }

    @Test
    void thePopupCountsCopilotsEarlierReviewsAndNamesTheLatest() {
        AppModel model =
                pullWith(PullFixtures.clean(), List.of(COPILOT, PullFixtures.review("bob", "APPROVED"), COPILOT));
        model.update(Command.COPILOT);
        assertEquals(2, popup(model).earlier());
        String frame = frame(model);
        assertTrue(frame.contains("Copilot has reviewed it 2 times, the latest 2d ago"), frame);
    }

    @Test
    void enterProposesTheEffortAndASecondEnterAsksCopilot() {
        AppModel model = pullWith(PullFixtures.clean(), List.of(COPILOT));
        model.update(Command.COPILOT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.COPILOT_REVIEW), detail(model).proposed());
        String frame = frame(model);
        assertTrue(frame.contains("another review of #42"), frame);
        assertTrue(frame.contains("It uses Copilot"), frame);

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.COPILOT_REVIEW, run.operation());
        assertEquals(Optional.of(new PullChange.CopilotReview(CopilotEffort.BALANCED, 1)), run.change());
        assertTrue(model.state().detailPopup().isEmpty(), "the popup closes while GitHub is asked");

        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.COPILOT_REVIEW, 42, true, "Asked Copilot to review #42"));
        Effect.LoadPull reload = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(
                EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.EVENTS),
                reload.parts(),
                "the request shows without r, among the reviewers and in the timeline");
        assertEquals(
                "Asked Copilot to review #42",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void escOnTheProposalGoesBackToThePopupAndNothingIsSent() {
        AppModel model = pullWith(PullFixtures.clean(), List.of());
        model.update(Command.COPILOT);
        model.update(Command.END);
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(CopilotEffort.ADAPTIVE, popup(model).chosen());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void aMergedPullRequestIsRefusedWithTheReason() {
        AppModel model =
                pullWith(PullFixtures.pull(WorkItem.State.MERGED, false, Optional.of(true), "clean", false), List.of());
        model.update(Command.COPILOT);
        assertTrue(detail(model).popup().isEmpty());
        assertEquals(
                "Copilot reviews open pull requests only: #42 is merged",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void thePopupWaitsForTheReviews() {
        AppModel model = PullFixtures.openingPull(PullFixtures.clean());
        model.update(Command.COPILOT);
        assertTrue(detail(model).popup().isEmpty());
        assertEquals(
                "Still loading the reviews", detail(model).note().orElseThrow().text());
    }

    @Test
    void theQuestionSaysHowOftenCopilotReviewedAndThatItCostsCredits() {
        assertEquals(
                "Ask Copilot to review #7 with the default effort? It uses Copilot credits.",
                PullPlan.question(7, new PullChange.CopilotReview(CopilotEffort.DEFAULT, 0)));
        assertEquals(
                "Ask Copilot for another review of #7 with max effort? It has reviewed it once already. It uses"
                        + " Copilot credits.",
                PullPlan.question(7, new PullChange.CopilotReview(CopilotEffort.MAX, 1)));
    }

    @Test
    void anIssueRefusesACopilotReview() {
        assertEquals(
                Optional.of("Request Copilot review is for pull requests"),
                IssuePlan.refusal(Optional.of(IssueFixtures.open()), PullOperation.COPILOT_REVIEW, Optional.empty()));
    }
}

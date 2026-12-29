package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Q asks users and teams to review a pull request, and withdraws a request, picked from a list. */
class ReviewersTest {

    /** #42 by alice, with bob and the core team of octocat asked to review. */
    private static AppModel openPull(WorkItem.State state) {
        PullRequest pull = PullFixtures.pull(state, false, Optional.of(true), "clean", false)
                .withReviewRequests(List.of("bob", "octocat/core"));
        return PullFixtures.openPull(PullFixtures.detail(pull));
    }

    private static AppModel openPull() {
        return openPull(WorkItem.State.OPEN);
    }

    private static PullScreen pull(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    private static PullPopup.Labels popup(AppModel model) {
        return assertInstanceOf(PullPopup.Labels.class, pull(model).shownPopup().orElseThrow());
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    @Test
    void theAuthorCannotBeTypedOrSuggested() {
        AppModel model = openPull();
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);
        model.onReviewers(load.requestId(), load.author(), List.of());
        model.update(Command.START_FILTER);
        Effect.LookupLogin search = (Effect.LookupLogin) model.update(new Action.Type('a'));
        model.onLoginSuggestions(search.requestId(), List.of("Alice", "amy"));
        assertEquals(List.of("octocat/core", "amy"), popup(model).shown());
        type(model, "LICE");
        assertTrue(popup(model).newName().isEmpty());
    }

    @Test
    void qOpensThePickerWithTheRequestsTickedAndAsksWhoCanReview() {
        AppModel model = openPull();

        Effect.LoadReviewers load = assertInstanceOf(Effect.LoadReviewers.class, model.update(Command.REVIEWERS));

        assertEquals(PullFixtures.GH_LUNA, load.repo());
        assertEquals("alice", load.author());
        PullPopup.Labels picker = popup(model);
        assertEquals(Picking.REVIEWERS, picker.picking());
        assertEquals(Set.of("bob", "octocat/core"), picker.chosen());
        assertFalse(model.state().quitAsked());
    }

    @Test
    void theAuthorIsNotOfferedSinceGitHubDoesNotLetThemReviewTheirOwnPullRequest() {
        AppModel model = openPull();
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);

        model.onReviewers(load.requestId(), "alice", List.of("Alice", "carol", "octocat/docs"));

        assertEquals(
                List.of("bob", "carol", "octocat/core", "octocat/docs"),
                popup(model).available().orElseThrow());
    }

    @Test
    void enterProposesTheRequestsChangedAndASecondEnterSendsThem() {
        AppModel model = openPull();
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);
        model.onReviewers(load.requestId(), "alice", List.of("bob", "carol", "octocat/core", "octocat/docs"));

        // bob is first: untick him; carol: tick her
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);

        PullChange.Reviewers change = new PullChange.Reviewers(List.of("carol"), List.of("bob"));
        assertEquals(Optional.of(PullOperation.REQUEST_REVIEWS), pull(model).proposed());
        assertEquals(Optional.of(change), pull(model).change());
        assertEquals("On #42, ask carol to review and withdraw the request to bob?", PullPlan.question(42, change));

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.REQUEST_REVIEWS, run.operation());
        assertEquals(Optional.of(change), run.change());
    }

    @Test
    void untouchedRequestsAreNotProposed() {
        AppModel model = openPull();
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);
        model.onReviewers(load.requestId(), "alice", List.of("carol"));

        model.update(Command.OPEN);

        assertTrue(pull(model).proposed().isEmpty());
        assertEquals(
                "The reviewers are unchanged", pull(model).note().orElseThrow().text());
    }

    @Test
    void aNameTypedThatGitHubDidNotListJoinsThePickerTicked() {
        AppModel model = openPull();
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);
        model.onReviewers(load.requestId(), "alice", List.of("carol"));

        model.update(Command.START_FILTER);
        type(model, "octocat/docs");
        assertEquals(Optional.of("octocat/docs"), popup(model).newName());
        model.update(Command.OPEN);

        assertTrue(popup(model).chosen().contains("octocat/docs"));
        assertEquals(Optional.of("octocat/docs"), popup(model).selected());
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(new PullChange.Reviewers(List.of("octocat/docs"), List.of())),
                pull(model).change());
    }

    @Test
    void aTeamOfAnotherOwnerIsRefused() {
        AppModel model = openPull();
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);
        model.onReviewers(load.requestId(), "alice", List.of("carol"));

        model.update(Command.START_FILTER);
        type(model, "elsewhere/core");
        model.update(Command.OPEN);

        assertFalse(popup(model).chosen().contains("elsewhere/core"));
        assertEquals(
                "Only a team of octocat can review here",
                popup(model).note().orElseThrow().text());
    }

    @Test
    void aFailedReadIsShownInThePicker() {
        AppModel model = openPull();
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);

        model.onReviewersFailure(load.requestId(), "Not Found");

        assertEquals(
                Optional.of("Cannot read who can review: Not Found"),
                popup(model).failure());
    }

    @Test
    void aMergedPullRequestAsksForNoReview() {
        AppModel model = openPull(WorkItem.State.MERGED);

        assertEquals(Effect.NONE, model.update(Command.REVIEWERS));

        assertTrue(pull(model).shownPopup().isEmpty());
        assertEquals(
                "GitHub asks for reviews on open pull requests only: #42 is merged",
                pull(model).note().orElseThrow().text());
    }

    @Test
    void theHeadIsReadAgainOnceTheRequestsChanged() {
        AppModel model = openPull();
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);
        model.onReviewers(load.requestId(), "alice", List.of("carol"));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        Effect.RunPull run = (Effect.RunPull) model.update(Command.OPEN);

        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.REQUEST_REVIEWS, 42, true, "Changed who is asked to review #42"));

        Effect.LoadPull reload = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.EVENTS), reload.parts());
    }

    @Test
    void theStatusBarOffersQAfterTheAssigneesAndTheReviewsLineNamesTheRequests() {
        AppModel model = openPull();

        List<KeyMap.Hint> hints = AppView.hintsFor(model.state(), 400);
        int assignees = hints.indexOf(new KeyMap.Hint("I", "assignees"));
        assertEquals(new KeyMap.Hint("Q", "reviewers"), hints.get(assignees + 1));

        String screen = Frames.toPlainText(Frames.render(
                new AppView(Theme.RGB, "1.2.3", TestClock.FIXED).render(model.state(), 120, 24), 120, 24));
        assertTrue(screen.contains("○ requested from bob, octocat/core"), screen);
    }

    @Test
    void qQuitsAsQEverywhereElse() {
        AppModel model = openPull();
        model.update(Command.EDIT_LABELS);

        model.update(Command.REVIEWERS);

        assertTrue(model.state().quitAsked());
        assertInstanceOf(PullPopup.Labels.class, pull(model).shownPopup().orElseThrow());
    }

    @Test
    void aMergedPullRequestDoesNotOfferQ() {
        AppModel model = openPull(WorkItem.State.MERGED);

        assertFalse(AppView.hintsFor(model.state(), 400).contains(new KeyMap.Hint("Q", "reviewers")));
    }
}

package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AuthorCount;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** What the author of the item on screen has open, in the title of its tile. */
class AuthorCountsTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static WorkItem by(int number, String author) {
        return new WorkItem(
                WorkItem.Kind.PULL_REQUEST,
                PullFixtures.GH_LUNA,
                number,
                "Change " + number,
                author,
                WorkItem.State.OPEN,
                false,
                Optional.of("feature"),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/pull/" + number);
    }

    private static AppModel listing(WorkItem... items) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(items)));
        model.onIssues(id, new Items.Ready(List.of(IssueFixtures.item())));
        model.update(Command.TAB_PULLS);
        return model;
    }

    private static Effect.LoadAuthorCount asked(AppModel model) {
        return Effects.find(model.followAuthor(), Effect.LoadAuthorCount.class);
    }

    private static void answer(AppModel model, int pulls, int issues) {
        model.onAuthorCount(asked(model).requestId(), Optional.of(new AuthorCount(pulls, issues)));
    }

    private static String frame(AppModel model, int width) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, 24), width, 24));
    }

    @Test
    void theSelectedItemSaysWhatItsAuthorHasOpen() {
        AppModel model = listing(by(42, "alice"));
        assertFalse(frame(model, 80).contains("open here"));

        answer(model, 2, 5);

        assertTrue(frame(model, 80).contains("Selected · alice has 2 PRs and 5 issues open here "), frame(model, 80));
    }

    @Test
    void theIssuesTabFollowsTheAuthorOfTheIssue() {
        AppModel model = listing(by(42, "alice"));
        model.update(Command.TAB_ISSUES);

        answer(model, 0, 1);

        assertTrue(frame(model, 80).contains("Selected · bob has 1 issue open here "), frame(model, 80));
    }

    @Test
    void anAuthorIsAskedOnceForAllTheirItems() {
        AppModel model = listing(by(42, "alice"), by(43, "alice"), by(44, "carol"));
        Effect.LoadAuthorCount read = asked(model);
        assertSame(Effect.NONE, model.followAuthor(), "already on its way");
        model.update(Command.MOVE_DOWN);
        assertSame(Effect.NONE, model.followAuthor(), "the same author");
        model.onAuthorCount(read.requestId(), Optional.of(new AuthorCount(2, 0)));
        assertSame(Effect.NONE, model.followAuthor());

        model.update(Command.MOVE_DOWN);
        assertEquals("carol", asked(model).login());
        assertFalse(frame(model, 80).contains("open here"), "never the count of another author");
    }

    @Test
    void anAuthorPassedOverIsNotAsked() {
        AppModel model = listing(by(42, "alice"), by(43, "carol"));
        long passed = asked(model).requestId();
        assertTrue(model.wantsAuthorCount(passed));

        model.update(Command.MOVE_DOWN);
        long current = asked(model).requestId();

        assertFalse(model.wantsAuthorCount(passed));
        assertTrue(model.wantsAuthorCount(current));
        model.onAuthorCount(passed, Optional.of(new AuthorCount(9, 9)));
        assertFalse(frame(model, 80).contains("open here"));
    }

    @Test
    void aRefreshAsksAgainAndKeepsTheCountMeanwhile() {
        AppModel model = listing(by(42, "alice"));
        answer(model, 2, 5);

        model.update(Command.REFRESH);
        Effect.LoadAuthorCount again = asked(model);
        assertTrue(frame(model, 80).contains("alice has 2 PRs and 5 issues"));

        model.onAuthorCount(again.requestId(), Optional.empty());
        assertTrue(frame(model, 80).contains("alice has 2 PRs and 5 issues"), "a failure keeps it too");
        assertSame(Effect.NONE, model.followAuthor(), "a failure is not asked in a loop");
    }

    @Test
    void aChangeOnGitHubAsksAgainOnceItsSearchSawIt() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        answer(model, 2, 0);
        model.update(Command.CLOSE);
        Effect.RunPull run = Effects.find(model.update(Command.OPEN), Effect.RunPull.class);

        model.onPullActionDone(new PullActionResult(run.requestId(), run.operation(), 42, true, "Closed #42"));

        assertEquals(AppModel.DISPATCH_DELAY, asked(model).delay());
    }

    @Test
    void anOpenPullRequestAndAnOpenIssueSayItInTheirTitle() {
        AppModel pull = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        answer(pull, 12, 3);
        assertTrue(
                frame(pull, 80).contains("Pull request · alice has 12 PRs and 3 issues open here "), frame(pull, 80));

        AppModel issue = IssueFixtures.opened(IssueFixtures.open(), List.of());
        answer(issue, 0, 4);
        assertTrue(frame(issue, 80).contains("Issue · bob has 4 issues open here "), frame(issue, 80));
    }

    @Test
    void aCountThatMissesTheItemItselfIsNotShown() {
        AppModel model = listing(by(42, "alice"));

        answer(model, 0, 3);

        assertFalse(frame(model, 80).contains("open here"));
    }

    @Test
    void aDeletedAccountIsNotAsked() {
        assertSame(Effect.NONE, listing(by(42, "ghost")).followAuthor());
    }

    @Test
    void aLongLoginIsCutAndTheCountsStay() {
        AppModel model = listing(by(42, "a-login-as-long-as-github-lets-them-be-x"));

        answer(model, 12, 34);

        assertTrue(frame(model, 60).contains("... has 12 PRs and 34 issues open here "), frame(model, 60));
    }
}

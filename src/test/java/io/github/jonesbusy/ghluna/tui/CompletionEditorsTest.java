package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.IssueTemplate;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.ReviewEvent;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * {@code #} and {@code @} complete in every Markdown editor, as on GitHub: the review's summary, a review comment, and
 * the description of a new issue or a new pull request. A title completes nothing.
 */
class CompletionEditorsTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static Effect type(AppModel model, String text) {
        Effect last = Effect.NONE;
        for (int codePoint : text.codePoints().toArray()) {
            Effect effect = model.update(new Action.Type(codePoint));
            if (effect != Effect.NONE) {
                last = effect;
            }
        }
        return last;
    }

    private static List<String> labels(AppModel model) {
        return model.state().completionOffer().orElseThrow().choices().stream()
                .map(Completion.Choice::label)
                .toList();
    }

    private static WorkItem issue(int number, String title) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                PullFixtures.GH_LUNA,
                number,
                title,
                "erin",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/" + number);
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    /** Types {@code #} then answers the read of the references with #7 and #71. */
    private static void offerReferences(AppModel model, String before) {
        Effect.LoadReferences load = assertInstanceOf(Effect.LoadReferences.class, type(model, before + "#"));
        model.onReferences(load.requestId(), List.of(issue(7, "Crash on start"), issue(71, "Slow list")));
    }

    @Test
    void theReviewSummaryCompletesAndTabPicksBeforeItSwitchesTheEvent() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.RESET);
        offerReferences(model, "See ");
        assertEquals(List.of("#7", "#71"), labels(model));
        assertEquals(KeyMap.COMPLETION_HINTS, AppView.hintsFor(model.state()));
        assertTrue(frame(model).contains("#71  Slow list"), frame(model));
        model.update(Command.NEXT_TAB);
        PullPopup.Review review = (PullPopup.Review) model.state().detailPopup().orElseThrow();
        assertEquals("See #7 ", review.edit().text());
        assertEquals(ReviewEvent.COMMENT, review.event(), "Tab picked the choice, not the next event");
        model.update(Command.NEXT_TAB);
        assertEquals(
                ReviewEvent.APPROVE,
                ((PullPopup.Review) model.state().detailPopup().orElseThrow()).event());
    }

    @Test
    void aReviewCommentCompletes() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(
                load.requestId(),
                List.of(new FileDiff(
                        "App.java", "", "modified", 1, 0, Optional.of("@@ -1,1 +1,2 @@\n class App {\n+    run();"))));
        model.onReviewThreads(load.threadsId(), List.of());
        PullPopup.Diff diff = (PullPopup.Diff) model.state().detailPopup().orElseThrow();
        DiffText.Layout layout = DiffText.layout(diff, AppView.readerTextWidth(80), true);
        int row = IntStream.range(0, layout.rows().size())
                .filter(index -> layout.anchorAt(index)
                        .filter(anchor -> anchor.side() == DiffText.Side.RIGHT && anchor.line() == 2)
                        .isPresent())
                .findFirst()
                .orElseThrow();
        while (((PullPopup.Diff) model.state().detailPopup().orElseThrow()).cursor() < row) {
            model.update(Command.MOVE_DOWN, 10, 80, 24);
        }
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        assertInstanceOf(
                PullPopup.ReviewCompose.class, model.state().detailPopup().orElseThrow());
        offerReferences(model, "Like ");
        type(model, "71");
        model.update(Command.OPEN);
        PullPopup.ReviewCompose done =
                (PullPopup.ReviewCompose) model.state().detailPopup().orElseThrow();
        assertEquals("Like #71 ", done.edit().text());
    }

    @Test
    void theNewIssueDescriptionCompletesButItsTitleDoesNot() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(id, new Items.Ready(List.of(issue(3, "Held by the tab"))));
        model.update(Command.TAB_ISSUES);
        Effect.LoadIssueTemplates load = (Effect.LoadIssueTemplates) model.update(Command.FORK);
        model.onIssueTemplates(
                load.requestId(), new IssueTemplates(List.of(), true, List.of(), PullFixtures.GH_LUNA.fullName()));
        if (((RepoPopup.NewIssue) model.state().repoPopup().orElseThrow())
                .draft()
                .isEmpty()) {
            model.update(Command.OPEN);
        }
        RepoPopup.NewIssue issue =
                (RepoPopup.NewIssue) model.state().repoPopup().orElseThrow();
        assertEquals(IssueTemplate.blank(), issue.draft().orElseThrow().template());
        assertTrue(issue.draft().orElseThrow().onTitle());

        assertEquals(Effect.NONE, type(model, "Fix #"), "the title completes nothing");
        assertTrue(model.state().completionOffer().isEmpty());
        model.update(Command.NEXT_TAB);
        offerReferences(model, "Follows ");
        assertEquals(List.of("#7", "#71", "#3"), labels(model), "the items the tabs hold join the search");
        assertTrue(frame(model).contains("#7  Crash on start"), frame(model));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        RepoPopup.NewIssue.Draft draft = ((RepoPopup.NewIssue)
                        model.state().repoPopup().orElseThrow())
                .draft()
                .orElseThrow();
        assertEquals("Follows #3 ", draft.body().text());
        assertEquals("Fix #", draft.title().text());
    }

    @Test
    void theNewPullRequestDescriptionCompletesAndEscClosesTheListFirst() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 0, 0, 0));
        Effect.LoadPullForm load = (Effect.LoadPullForm) model.update(Command.FORK);
        model.onPullForm(
                load.requestId(),
                List.of(new RepoPopup.NewPull.Target(PullFixtures.GH_LUNA, "main")),
                Optional.empty(),
                Optional.of("Add a key"));
        offerReferences(model, "Closes ");
        type(model, "crash");
        assertEquals(List.of("#7"), labels(model));
        model.update(Command.CLOSE_OVERLAY);
        RepoPopup.NewPull pull = (RepoPopup.NewPull) model.state().repoPopup().orElseThrow();
        assertEquals("Closes #crash", pull.message().body().text());
        assertTrue(model.state().completionOffer().isEmpty());
        assertTrue(model.state().repoPopup().isPresent(), "Esc closed the list, not the form");
    }
}

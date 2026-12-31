package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.PullFixtures.clean;
import static io.github.jonesbusy.ghluna.tui.PullFixtures.comment;
import static io.github.jonesbusy.ghluna.tui.PullFixtures.withComments;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReferenceNavigationTest {

    private static final String SEVEN = "https://github.com/octocat/gh-luna/issues/7";
    private static final String ELSEWHERE = "https://github.com/tamboui/tamboui/issues/659";

    /** #42 open, with a comment that names #7 of its repository and a pull request of another one. */
    private static AppModel withReferences() {
        return PullFixtures.openPull(withComments(
                clean(),
                List.of(comment("octocat", "See #7 and tamboui/tamboui#659.", "2026-12-01T10:00:00Z")),
                List.of()));
    }

    static Effect openCommentLink(AppModel model, Command direction) {
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(direction);
        return model.update(Command.OPEN);
    }

    @Test
    void aReferenceHereAsksWhatItIsThenOpensItAndEscComesBack() {
        AppModel model = withReferences();

        Effect.ResolveReference resolve =
                assertInstanceOf(Effect.ResolveReference.class, openCommentLink(model, Command.NEXT_LINK));

        assertEquals(7, resolve.number());
        assertEquals(PullFixtures.GH_LUNA, resolve.repo());
        Effect.LoadIssue load =
                assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertEquals(7, load.number());
        RepoWork work = model.state().open().work();
        assertEquals(Section.ISSUES, work.section());
        assertEquals(42, work.issue().orElseThrow().back().orElseThrow().number());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to #42")));

        Effect.LoadPull back = assertInstanceOf(Effect.LoadPull.class, model.update(Command.CLOSE_OVERLAY));
        assertEquals(42, back.number());
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().open().work().detailOpen());
    }

    @Test
    void aPullRequestOpensOnItsOwnScreen() {
        AppModel model = withReferences();
        Effect.ResolveReference resolve =
                assertInstanceOf(Effect.ResolveReference.class, openCommentLink(model, Command.NEXT_LINK));

        Effect.LoadPull load = assertInstanceOf(
                Effect.LoadPull.class, model.onReference(resolve.requestId(), WorkItem.Kind.PULL_REQUEST));

        assertEquals(7, load.number());
        assertEquals(
                42,
                model.state()
                        .open()
                        .work()
                        .pull()
                        .orElseThrow()
                        .back()
                        .orElseThrow()
                        .number());
    }

    @Test
    void aReferenceElsewhereOpensWithItsRepositoryAndEscComesBack() {
        AppModel model = withReferences();
        RepoRef tamboui = new RepoRef("tamboui", "tamboui");

        Effect.ResolveReference resolve =
                assertInstanceOf(Effect.ResolveReference.class, openCommentLink(model, Command.PREVIOUS_LINK));

        assertEquals(tamboui, resolve.repo());
        assertEquals(659, resolve.number());
        Effect.Batch open = assertInstanceOf(
                Effect.Batch.class, model.onReference(resolve.requestId(), WorkItem.Kind.PULL_REQUEST));
        assertTrue(
                open.effects().stream()
                        .anyMatch(effect -> effect instanceof Effect.LoadPull load
                                && load.repo().equals(tamboui)
                                && load.number() == 659),
                open.toString());
        assertEquals(tamboui, model.state().open().repo());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to octocat/gh-luna#42")));

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(PullFixtures.GH_LUNA, model.state().open().repo());
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
    }

    @Test
    void aReferenceToTheRepositoryInAnotherCaseOpensHere() {
        AppModel model = PullFixtures.openPull(withComments(
                clean(), List.of(comment("octocat", "Octocat/GH-Luna#7", "2026-12-01T10:00:00Z")), List.of()));

        Effect.ResolveReference resolve =
                assertInstanceOf(Effect.ResolveReference.class, openCommentLink(model, Command.NEXT_LINK));

        assertEquals(PullFixtures.GH_LUNA, resolve.repo());
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertEquals(PullFixtures.GH_LUNA, model.state().open().repo());
    }

    @Test
    void anAnswerForAPullRequestLeftIsDropped() {
        AppModel model = withReferences();
        Effect.ResolveReference resolve =
                assertInstanceOf(Effect.ResolveReference.class, openCommentLink(model, Command.NEXT_LINK));

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Effect.NONE, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertFalse(model.state().open().work().detailOpen());
    }

    @Test
    void aFailureSaysWhyOnTheScreen() {
        AppModel model = withReferences();
        Effect.ResolveReference resolve =
                assertInstanceOf(Effect.ResolveReference.class, openCommentLink(model, Command.NEXT_LINK));

        model.onReferenceFailure(resolve.requestId(), "Not Found");

        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals("Cannot open #7: Not Found", pull.note().orElseThrow().text());
    }

    @Test
    void inTheCommentPopupTabChoosesALinkOOpensItOnGitHubAndEnterOpensOneHere() {
        AppModel model = withReferences();
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(model.state().reader().isPresent());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "link")));
        assertEquals(Effect.NONE, model.update(Command.OPEN_BROWSER), "o opens nothing before Tab chooses a link");

        model.update(Command.NEXT_TAB);
        assertEquals(0, model.state().reader().orElseThrow().link());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("enter", "open")));
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER));

        model.update(Command.NEXT_TAB);
        assertEquals(new Effect.OpenUrl(ELSEWHERE), model.update(Command.OPEN_BROWSER));
        assertTrue(
                AppView.hintsFor(model.state()).contains(new KeyMap.Hint("enter", "open")),
                "Enter opens a reference of another repository too");
        model.update(Command.NEXT_TAB);
        assertEquals(0, model.state().reader().orElseThrow().link(), "Tab goes round");
        model.update(Command.PREVIOUS_TAB);
        assertEquals(1, model.state().reader().orElseThrow().link());
        model.update(Command.PREVIOUS_TAB);
        model.update(Command.NEXT_LINK);
        assertEquals(1, model.state().reader().orElseThrow().link(), "] chooses as Tab does");
        model.update(Command.PREVIOUS_LINK);
        assertEquals(0, model.state().reader().orElseThrow().link());

        Effect.ResolveReference resolve = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.OPEN));
        assertEquals(7, resolve.number());
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertTrue(model.state().reader().isEmpty(), "the popup closes as the issue opens");
    }
}

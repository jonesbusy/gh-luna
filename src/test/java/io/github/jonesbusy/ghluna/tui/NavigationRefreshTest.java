package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.FeedSource;
import io.github.jonesbusy.ghluna.github.ProfileClient.PackageEntry;
import io.github.jonesbusy.ghluna.github.ProfileClient.Pin;
import io.github.jonesbusy.ghluna.github.ProfileClient.Profile;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** What a change or a jump leaves on the screens behind it, and the keys their status bar offers. */
class NavigationRefreshTest {

    private static AppModel home() {
        return new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
    }

    /** The Search screen with #42 and #43 found, the cursor on #42. */
    private static AppModel searched() {
        AppModel model = home();
        model.update(Command.NEXT_TAB);
        Effect.GlobalQuery query = GlobalSearchTest.submit(model, "is:pr");
        model.onGlobalSearch(query.requestId(), new Items.Ready(List.of(PullFixtures.item(42), PullFixtures.item(43))));
        return model;
    }

    private static Profile alice() {
        return new Profile(
                "Alice",
                false,
                "",
                "",
                "",
                "",
                1,
                List.of(new Pin("Alice/demo", "", "", 1), new Pin("Alice/other", "", "", 1)),
                "",
                "",
                "",
                false,
                null,
                null,
                "",
                List.of("Org"),
                false);
    }

    private static AppModel onProfile(AppModel model) {
        model.profiles.show(900, "Alice");
        model.profiles.answer(900, Optional.of(alice()), "");
        return model;
    }

    private static Optional<String> hint(AppModel model, String key) {
        return AppView.hintsFor(model.state()).stream()
                .filter(hint -> hint.key().equals(key))
                .map(KeyMap.Hint::label)
                .findFirst();
    }

    private static void type(AppModel model, String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(c -> model.update(new Action.Type(c)));
    }

    // Search

    @Test
    void aPullRequestClosedFromTheSearchShowsClosedThere() {
        AppModel model = searched();
        long read = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(read, PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CLOSE);
        Effect.RunPull close = Effects.find(model.update(Command.OPEN), Effect.RunPull.class);
        assertEquals(PullOperation.CLOSE, close.operation());
        model.onPullActionDone(new PullActionResult(close.requestId(), PullOperation.CLOSE, 42, true, "Closed"));
        while (model.state().screen() == Screen.REPOSITORY) {
            model.update(Command.CLOSE_OVERLAY);
        }
        assertEquals(Screen.SEARCH, model.state().screen());
        assertEquals(
                List.of(WorkItem.State.CLOSED, WorkItem.State.OPEN),
                model.state().search().rows().stream().map(WorkItem::state).toList());
    }

    @Test
    void theSearchFollowsTheLabelsReadWithThePullRequest() {
        AppModel model = searched();
        long read = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullHead(read, PullFixtures.labelled("bug"));
        assertEquals(List.of("bug"), model.state().search().rows().getFirst().labels());
    }

    @Test
    void refreshingTheSearchKeepsTheRowsThePagesAndTheCursor() {
        AppModel model = home();
        model.update(Command.NEXT_TAB);
        Effect.GlobalQuery query = GlobalSearchTest.submit(model, "is:pr");
        model.onGlobalSearch(
                query.requestId(), new Items.Ready(List.of(PullFixtures.item(42)), Optional.empty(), true));
        Effect.GlobalQuery more = assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.MOVE_DOWN));
        model.onGlobalSearch(
                more.requestId(),
                new Items.Ready(
                        List.of(PullFixtures.item(43)), Optional.empty(), false, 2, false, OptionalInt.empty()));
        model.update(Command.END);
        assertEquals(43, model.state().search().selected().orElseThrow().number());

        Effect.GlobalQuery again = assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.REFRESH));
        assertEquals(1, again.page());
        assertEquals(2, again.pages());
        assertEquals(2, model.state().search().rows().size());
        assertEquals(Effect.NONE, model.update(Command.REFRESH), "the read runs already");
        model.onGlobalSearch(
                again.requestId(),
                new Items.Ready(List.of(PullFixtures.item(44), PullFixtures.item(43), PullFixtures.item(42))));
        assertEquals(43, model.state().search().selected().orElseThrow().number());
    }

    @Test
    void aFailedRefreshKeepsTheResultsAndSaysWhy() {
        AppModel model = searched();
        Effect.GlobalQuery again = assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.REFRESH));
        model.onGlobalSearch(again.requestId(), new Items.Failed("No network"));
        assertEquals(2, model.state().search().rows().size());
        assertTrue(ScreensGoldenTest.frame(model, 80, 16).contains("No network"));
    }

    @Test
    void theSearchSaysWhatACopyDid() {
        AppModel model = searched();
        model.onCopied(new Note(true, "Link copied"));
        assertTrue(ScreensGoldenTest.frame(model, 80, 16).contains("Link copied"));
        model.update(Command.MOVE_DOWN);
        assertFalse(ScreensGoldenTest.frame(model, 80, 16).contains("Link copied"));
    }

    @Test
    void aResultDoesNotOpenOverAChangeThatRuns() {
        AppModel model = searched();
        long read = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(read, PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CLOSE);
        Effect.RunPull close = Effects.find(model.update(Command.OPEN), Effect.RunPull.class);
        model.update(Command.CLOSE_OVERLAY);
        if (model.state().screen() == Screen.SEARCH) {
            model.update(Command.MOVE_DOWN);
            assertEquals(Effect.NONE, model.update(Command.OPEN));
            assertEquals(Screen.SEARCH, model.state().screen());
            assertTrue(model.state().search().note().isPresent());
        }
        model.onPullActionDone(new PullActionResult(close.requestId(), PullOperation.CLOSE, 42, true, "Closed"));
        assertEquals(
                WorkItem.State.CLOSED, model.state().search().rows().getFirst().state());
    }

    // Force push

    @Test
    void aForcePushReadsGitHubAgainToo() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("feat/x", Optional.of("origin/feat/x"), 1, 1, 0, 0));
        Effect.CheckLease check = assertInstanceOf(Effect.CheckLease.class, model.update(Command.PUSH));
        model.onLease(check.requestId(), new Git.Lease("feat/x", "origin", "new", "old", List.of("1234567 Title")));
        Effect.ForcePush push = assertInstanceOf(Effect.ForcePush.class, model.update(Command.OPEN));
        Effect after = model.onRewriteDone(push.requestId(), new Note(true, "Pushed with lease"));
        assertNotNull(Effects.find(after, Effect.LoadWork.class));
        assertNotNull(Effects.find(after, Effect.LoadRepo.class));
        assertEquals(
                "Pushed with lease", model.state().open().note().orElseThrow().text());
    }

    // Hints

    @Test
    void tabHintsNameTheNextScreen() {
        AppModel model = home();
        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertEquals(Optional.of("search"), hint(model, "tab"));
        assertEquals(Optional.of("refresh"), hint(model, "r"));
        model.update(Command.NEXT_TAB);
        assertEquals(Optional.of("inbox"), hint(model, "tab"));
        model.update(Command.NEXT_TAB);
        assertEquals(Screen.INBOX, model.state().screen());
        assertEquals(Optional.of("feed"), hint(model, "tab"));
        assertEquals(Optional.of("refresh"), hint(model, "r"));
        model.update(Command.SHOW_PICKER);
        assertEquals(Optional.of("refresh"), hint(model, "r"));
    }

    @Test
    void searchOffersTheBrowserTheHelpAndQuit() {
        AppModel model = searched();
        for (String key : List.of("o", "r", "?", "q")) {
            assertTrue(hint(model, key).isPresent(), key);
        }
    }

    @Test
    void escSaysItClearsTheFilterFirst() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CLOSE_OVERLAY);
        String before = hint(model, "esc").orElseThrow();
        type(model, "add");
        model.update(Command.OPEN);
        while (model.state().open().work().detailOpen()) {
            model.update(Command.CLOSE_OVERLAY);
        }
        assertEquals(Optional.of("clear filter"), hint(model, "esc"));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(Optional.of(before), hint(model, "esc"));
    }

    @Test
    void homeScreensSayEscClearsTheirFilter() {
        for (Command screen : List.of(Command.SHOW_DASHBOARD, Command.SHOW_INBOX, Command.SHOW_PICKER)) {
            AppModel model = home();
            model.update(screen);
            assertEquals(Optional.empty(), hint(model, "esc"), screen.name());
            type(model, "x");
            model.update(Command.MOVE_DOWN);
            assertEquals(Optional.of("clear filter"), hint(model, "esc"), screen.name());
            model.update(Command.CLOSE_OVERLAY);
            assertEquals(Optional.empty(), hint(model, "esc"), screen.name());
        }
    }

    @Test
    void aProfileBehindLeavesTheEscOfAQuestionAlone() {
        AppModel model = onProfile(home());
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.QUIT);
        assertEquals(KeyMap.QUIT_HINTS, AppView.hintsFor(model.state()));
    }
}

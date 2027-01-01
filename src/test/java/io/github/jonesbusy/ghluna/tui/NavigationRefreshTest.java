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

    // Profiles

    @Test
    void refreshingAProfileKeepsTheCursor() {
        AppModel model = onProfile(home());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        ProfileModel.Destination chosen = model.state().profile().selected();
        assertEquals("Alice/other", chosen.name());
        Effect.LoadProfile read = Effects.find(model.update(Command.REFRESH), Effect.LoadProfile.class);
        assertEquals(chosen, model.state().profile().selected());
        model.profiles.answer(read.requestId(), Optional.of(alice()), "");
        assertEquals(chosen, model.state().profile().selected());
        model.update(Command.END);
        assertEquals("Org", model.state().profile().selected().name());
        model.update(Command.HOME);
        assertEquals(0, model.state().profile().cursor());
    }

    @Test
    void refreshingThePackagesKeepsTheRows() {
        AppModel model = onProfile(home());
        Effect.LoadPackages load = assertInstanceOf(Effect.LoadPackages.class, model.update(Command.PUSH));
        PackageEntry first = new PackageEntry("a", "maven", "", "");
        PackageEntry second = new PackageEntry("b", "maven", "", "");
        model.profiles.listed(load.requestId(), List.of(first, second), "");
        model.update(Command.END);
        Effect.LoadPackages again = assertInstanceOf(Effect.LoadPackages.class, model.update(Command.REFRESH));
        assertEquals(second, model.state().profile().packages().list().selected());
        model.profiles.listed(again.requestId(), List.of(new PackageEntry("0", "maven", "", ""), first, second), "");
        assertEquals(second, model.state().profile().packages().list().selected());
        Effect.LoadPackages failing = assertInstanceOf(Effect.LoadPackages.class, model.update(Command.REFRESH));
        model.profiles.listed(failing.requestId(), List.of(), "No network");
        assertEquals(second, model.state().profile().packages().list().selected());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("No network"));
    }

    @Test
    void quitHelpAndDoctorWorkOnAProfile() {
        AppModel model = onProfile(home());
        assertEquals(Effect.QUIT, model.update(Command.EXIT));
        model.update(Command.QUIT);
        assertTrue(model.state().quitAsked());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Quit gh-luna?"));
        assertEquals(KeyMap.QUIT_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().quitAsked());
        assertEquals("Alice", model.state().profile().login());

        model.update(Command.TOGGLE_HELP);
        assertTrue(model.state().helpVisible());
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().helpVisible());
        assertEquals("Alice", model.state().profile().login());

        model.update(Command.DOCTOR);
        assertTrue(model.state().doctor().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().doctor().isEmpty());
        assertEquals("Alice", model.state().profile().login());
        model.update(Command.QUIT);
        assertEquals(Effect.QUIT, model.update(Command.OPEN));
    }

    @Test
    void escBackToAProfileKeepsWhatChangedMeanwhile() {
        AppModel model = onProfile(searched());
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        long id = model.state().dashboard().requestId();
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(PullFixtures.item(7))));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("Alice", model.state().profile().login());
        assertEquals(
                new Items.Ready(List.of(PullFixtures.item(7))),
                model.state().dashboard().items(Dashboard.Group.ASSIGNED));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.SEARCH, model.state().screen());
        assertEquals(2, model.state().search().rows().size());
    }

    @Test
    void escBackToAProfileReadsTheRepositoryUnderItAgain() {
        AppModel model =
                onProfile(PullFixtures.openPull(PullFixtures.withComments(PullFixtures.clean(), List.of(), List.of())));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals("Alice/demo", model.state().open().repo().fullName());
        Effect back = model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                PullFixtures.GH_LUNA, Effects.find(back, Effect.LoadRepo.class).repo());
        assertEquals(42, Effects.find(back, Effect.LoadPull.class).number());
    }

    @Test
    void leavingForAnotherHomeForgetsTheProfile() {
        AppModel model = onProfile(home());
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Optional.of("back to @Alice"), hint(model, "esc"));
        model.update(Command.SHOW_DASHBOARD);
        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertEquals("", model.state().profileBack());
        long id = model.state().dashboard().requestId();
        model.onDashboard(id, model.state().dashboard().focus(), new Items.Ready(List.of(PullFixtures.item(42))));
        model.update(Command.OPEN);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        // From the pull request to the tabs of its repository, which Esc leaves for the dashboard
        model.update(Command.NEXT_TAB);
        assertEquals(Optional.of("back to dashboard"), hint(model, "esc"));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertNull(model.state().profile());
    }

    @Test
    void leavingAProfilesActivityGivesTheFeedBack() {
        AppModel model = onProfile(home());
        FeedSource usual = model.state().feed().source();
        model.update(Command.WITHDRAW_REVIEW);
        assertInstanceOf(FeedSource.PublicProfile.class, model.state().feed().source());
        model.update(Command.SHOW_DASHBOARD);
        assertEquals(usual, model.state().feed().source());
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

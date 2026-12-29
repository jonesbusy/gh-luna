package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.IDEAS;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.discussion;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.discussions;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.enabled;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.onTab;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.page;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.repository;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.tab;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The discussions tab: where it shows, when it reads, and how its list grows and is read again. */
class DiscussionsTabTest {

    private static Section section(AppModel model) {
        return model.state().open().work().section();
    }

    private static List<String> keys(AppModel model) {
        return AppView.hintsFor(model.state()).stream().map(KeyMap.Hint::key).toList();
    }

    private static Effect.LoadDiscussions load(Effect effect) {
        return Effects.find(effect, Effect.LoadDiscussions.class);
    }

    private static boolean asksDiscussions(Effect effect) {
        return Effects.flatten(effect).stream().anyMatch(Effect.LoadDiscussions.class::isInstance);
    }

    private static List<Integer> numbers(AppModel model) {
        return tab(model).rows().stream().map(Discussion::number).toList();
    }

    private static List<Discussion> many(int first, int count) {
        List<Discussion> all = new ArrayList<>();
        for (int number = first; number > first - count; number--) {
            all.add(discussion(number, "Discussion " + number, IDEAS));
        }
        return all;
    }

    /** The first page of 250 read, the cursor at its top. */
    private static AppModel onManyDiscussions() {
        AppModel model = repository();
        Effect.LoadDiscussions load = load(model.update(Command.TAB_DISCUSSIONS));
        model.discussions().onDiscussions(load.requestId(), page(many(1000, 100), 250, "c1"), 1);
        return model;
    }

    @Test
    void theTabIsReachedByItsKeyAndByTabBothWays() {
        AppModel model = repository();
        load(model.update(Command.TAB_DISCUSSIONS));
        assertEquals(Section.DISCUSSIONS, section(model));

        model.update(Command.NEXT_TAB);
        assertEquals(Section.OVERVIEW, section(model));
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Section.DISCUSSIONS, section(model));
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Section.AGENTS, section(model));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "discussions")));
        model.update(Command.NEXT_TAB);
        assertEquals(Section.DISCUSSIONS, section(model));
    }

    @Test
    void withoutDiscussionsThereIsNoTabNoHintAndNoRequest() {
        RepoInfo.Details disabled = enabled().withDiscussions(false);
        for (RepoInfo info : List.of(disabled, new RepoInfo.Unavailable("offline"))) {
            AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), info);
            assertSame(Effect.NONE, model.update(Command.TAB_DISCUSSIONS));
            assertEquals(Section.OVERVIEW, section(model));
            model.update(Command.PREVIOUS_TAB);
            assertEquals(Section.AGENTS, section(model), "Shift+Tab skips it");
            assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "overview")));
            model.update(Command.NEXT_TAB);
            assertEquals(Section.OVERVIEW, section(model), "Tab skips it");
            assertFalse(asksDiscussions(model.update(Command.REFRESH)));
            assertFalse(ScreensGoldenTest.frame(model, 120, 24).contains("Discussions"));
        }
    }

    @Test
    void theDiscussionsAreReadOnlyOnceTheTabIsShown() {
        AppModel model = repository();
        assertFalse(asksDiscussions(model.update(Command.REFRESH)), "never looked at: not read again either");

        Effect.LoadDiscussions load = load(model.update(Command.TAB_DISCUSSIONS));
        assertEquals(1, load.pages());
        assertFalse(load.scope().closed());
        model.discussions().onDiscussions(load.requestId(), page(discussions(), 5, ""), 1);
        model.update(Command.TAB_OVERVIEW);
        assertFalse(asksDiscussions(model.update(Command.TAB_DISCUSSIONS)));
    }

    @Test
    void discussionsTurnedOffLeaveTheirTabForTheOverview() {
        AppModel model = onTab();
        model.update(Command.REFRESH);
        model.onRepoInfo(model.state().open().requestId(), enabled().withDiscussions(false));
        assertEquals(Section.OVERVIEW, section(model));

        AppModel elsewhere = repository();
        elsewhere.update(Command.TAB_ISSUES);
        elsewhere.update(Command.REFRESH);
        elsewhere.onRepoInfo(elsewhere.state().open().requestId(), enabled().withDiscussions(false));
        assertEquals(Section.ISSUES, section(elsewhere), "another tab stays");
    }

    @Test
    void aRefreshKeepsTheRowsAndTheCursorsDiscussion() {
        AppModel model = onTab();
        model.update(Command.MOVE_DOWN);
        assertEquals(12, tab(model).selected().orElseThrow().number());

        Effect.LoadDiscussions load = load(model.update(Command.REFRESH));
        assertEquals(5, tab(model).rows().size());
        List<Discussion> next = new ArrayList<>(discussions());
        next.add(1, discussion(99, "A new one", IDEAS));
        model.discussions().onDiscussions(load.requestId(), page(next, 6, ""), 1);

        assertEquals(12, tab(model).selected().orElseThrow().number());
        assertEquals(6, tab(model).rows().size());
    }

    @Test
    void cListsTheClosedOnesTooAndAnAnswerForTheScopeLeftIsDropped() {
        AppModel model = onTab();
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("c", "show closed")));
        Effect.LoadDiscussions closed = load(model.update(Command.CHANGE_SCOPE));
        assertTrue(closed.scope().closed());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("c", "open only")));
        Effect.LoadDiscussions open = load(model.update(Command.CHANGE_SCOPE));
        assertFalse(open.scope().closed());

        model.discussions().onDiscussions(closed.requestId(), page(many(500, 3), 3, ""), 1);
        assertEquals(5, tab(model).rows().size(), "the user went back to the open ones");
        model.discussions().onDiscussions(open.requestId(), page(many(600, 2), 2, ""), 1);
        assertEquals(List.of(599, 600), numbers(model));
    }

    @Test
    void anotherScopeThatCannotBeReadShowsNoRowsOfTheOneBefore() {
        AppModel model = onTab();
        Effect.LoadDiscussions closed = load(model.update(Command.CHANGE_SCOPE));
        model.discussions().onDiscussionsFailure(closed.requestId(), "offline");
        assertTrue(tab(model).rows().isEmpty());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Cannot read the discussions: offline"));
    }

    @Test
    void aRefreshThatFailsKeepsTheRows() {
        AppModel model = onTab();
        Effect.LoadDiscussions load = load(model.update(Command.REFRESH));
        model.discussions().onDiscussionsFailure(load.requestId(), "offline");
        assertEquals(5, tab(model).rows().size());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Cannot read the discussions: offline"));
    }

    @Test
    void anAnswerForARepositorySinceLeftIsDropped() {
        AppModel left = repository();
        Effect.LoadDiscussions load = load(left.update(Command.TAB_DISCUSSIONS));
        load(left.update(Command.REFRESH));
        left.discussions().onDiscussions(load.requestId(), page(discussions(), 5, ""), 1);
        assertTrue(tab(left).discussions().isEmpty());

        AppModel none = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        none.discussions().onDiscussions(1, page(discussions(), 5, ""), 1);
        none.discussions().onMoreDiscussionsFailure(1, "offline");
        assertTrue(none.state().open() == null);
    }

    @Test
    void theNextPageIsReadOnMovementAndAddsEachDiscussionOnce() {
        AppModel model = onManyDiscussions();
        assertSame(Effect.NONE, model.update(Command.MOVE_DOWN), "far from the end, nothing is read");

        Effect.LoadMoreDiscussions more = Effects.find(model.update(Command.END), Effect.LoadMoreDiscussions.class);
        assertEquals("c1", more.after());
        assertSame(Effect.NONE, model.update(Command.MOVE_UP), "it is read once");
        int on = tab(model).selected().orElseThrow().number();

        model.discussions().onMoreDiscussions(more.requestId(), page(many(901, 100), 250, "c2"));

        assertEquals(199, tab(model).rows().size(), "901 was on both pages");
        assertEquals(on, tab(model).selected().orElseThrow().number());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Discussions 199 of 250"));

        Effect.LoadDiscussions again = load(model.update(Command.REFRESH));
        assertEquals(2, again.pages(), "a refresh reads as far back as was scrolled");
    }

    @Test
    void aFailedPageKeepsTheOnesBeforeItAndIsAskedAgainOnMovement() {
        AppModel model = onManyDiscussions();
        Effect.LoadMoreDiscussions more = Effects.find(model.update(Command.END), Effect.LoadMoreDiscussions.class);
        model.discussions().onMoreDiscussionsFailure(more.requestId(), "offline");

        assertEquals(100, tab(model).rows().size());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Cannot read older discussions: offline"));
        Effects.find(model.update(Command.MOVE_UP), Effect.LoadMoreDiscussions.class);
    }

    @Test
    void aPageForTheListARefreshReplacesIsDropped() {
        AppModel model = onManyDiscussions();
        Effect.LoadMoreDiscussions more = Effects.find(model.update(Command.END), Effect.LoadMoreDiscussions.class);
        model.update(Command.REFRESH);
        model.discussions().onMoreDiscussions(more.requestId(), page(many(900, 100), 250, "c2"));
        assertEquals(100, tab(model).rows().size());
        assertSame(Effect.NONE, model.update(Command.MOVE_UP), "it does not grow while it is read again");
    }

    @Test
    void theListDoesNotShrinkWhileARefreshReadsItsPages() {
        AppModel model = onManyDiscussions();
        Effect.LoadMoreDiscussions more = Effects.find(model.update(Command.END), Effect.LoadMoreDiscussions.class);
        model.discussions().onMoreDiscussions(more.requestId(), page(many(900, 100), 250, "c2"));
        model.update(Command.END);
        int on = tab(model).selected().orElseThrow().number();

        long id = load(model.update(Command.REFRESH)).requestId();
        model.discussions()
                .onDiscussions(id, new DiscussionClient.Listed(many(1000, 100), 250, Optional.of("d1"), true), 1);
        assertEquals(200, tab(model).rows().size());
        assertEquals(on, tab(model).selected().orElseThrow().number());

        model.discussions()
                .onDiscussions(id, new DiscussionClient.Listed(many(1000, 199), 249, Optional.of("d2"), false), 2);
        assertEquals(199, tab(model).rows().size(), "one was closed meanwhile");
    }

    @Test
    void oOpensTheDiscussionOrTheListAndCapitalOCopiesIt() {
        AppModel model = onTab();
        model.update(Command.MOVE_DOWN);
        String url = "https://github.com/octocat/gh-luna/discussions/12";
        assertEquals(new Effect.OpenUrl(url), model.update(Command.OPEN_BROWSER));
        assertEquals(
                url,
                Effects.find(model.update(Command.COPY_LINK), Effect.Copy.class).text());
        model.onCopied(new AppState.OpenRepo.Note(true, "Copied"));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("✓ Copied"));

        AppModel unread = repository();
        unread.update(Command.TAB_DISCUSSIONS);
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/discussions"),
                unread.update(Command.OPEN_BROWSER));
    }

    @Test
    void escGoesHomeAndSaysSo() {
        AppModel model = onTab();
        assertTrue(
                AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to dashboard")),
                keys(model).toString());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void loadingEmptyAndSignedOutAreWorded() {
        AppModel model = repository();
        long id = load(model.update(Command.TAB_DISCUSSIONS)).requestId();
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Asking GitHub for the discussions"));
        model.discussions().onDiscussionsSignIn(id);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Sign in to see the discussions"));

        AppModel empty = repository();
        id = load(empty.update(Command.TAB_DISCUSSIONS)).requestId();
        empty.discussions().onDiscussions(id, page(List.of(), 0, ""), 1);
        assertTrue(ScreensGoldenTest.frame(empty, 80, 24).contains("No open discussions in this repository."));
        id = load(empty.update(Command.CHANGE_SCOPE)).requestId();
        empty.discussions().onDiscussions(id, page(List.of(), 0, ""), 1);
        assertTrue(ScreensGoldenTest.frame(empty, 80, 24).contains("No discussions in this repository."));
    }

    @Test
    void everyTabFitsTheHeader() {
        AppModel model = onManyDiscussions();
        String[] all = {"Overview", "Pulls", "Issues", "Actions", "Releases", "Agents", "Discuss"};
        for (int width : new int[] {60, 80}) {
            String header = ScreensGoldenTest.frame(model, width, 24)
                    .lines()
                    .findFirst()
                    .orElseThrow();
            for (String label : all) {
                assertTrue(header.contains(label), width + ": " + header);
            }
        }
        String header =
                ScreensGoldenTest.frame(model, 80, 24).lines().findFirst().orElseThrow();
        assertTrue(header.contains("Discuss 250"), header);
    }

    @Test
    void goldenFrames() throws IOException {
        AppModel model = onTab();
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("discussions-60x16.txt", model, 60, 16);
        ScreensGoldenTest.assertGolden("discussions-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("discussions-120x24.txt", model, 120, 24);
    }
}

package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/**
 * A repository with more releases than one read holds: the tab grows at its end as the cursor nears it, a refresh keeps
 * what was read, and the tab counts every release GitHub has.
 */
class LargeReleasesTest {

    private static final int FIRST = 300;

    /** Releases with ids down from {@code first}, the newest first; the first of all is the latest. */
    private static List<Release> releases(int first, int count) {
        List<Release> releases = new ArrayList<>();
        for (int id = first; id > first - count; id--) {
            releases.add(ReleasesTest.release(id + 1000, "v" + id, "Release " + id, false, false, id == FIRST, 0));
        }
        return releases;
    }

    private static ReleasesTab.Paging paging(int pages, boolean more, boolean reading) {
        return new ReleasesTab.Paging(pages, more, reading, OptionalInt.of(12_703), OptionalLong.empty());
    }

    /** On the releases tab, with the first {@link #FIRST} of 12703 releases read and more on GitHub. */
    private static AppModel onManyReleases() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases load = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        assertEquals(WorkClient.FIRST_PAGES, load.pages());
        model.onReleases(
                load.requestId(),
                releases(FIRST, FIRST),
                Optional.empty(),
                paging(WorkClient.FIRST_PAGES, true, false));
        return model;
    }

    private static ReleasesTab tab(AppModel model) {
        return model.state().open().work().releases();
    }

    private static String screen(AppModel model) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 120, 40), 120, 40));
    }

    @Test
    void theTopOfTheListReadsNothingMore() {
        AppModel model = onManyReleases();
        assertSame(Effect.NONE, model.update(Command.MOVE_DOWN));
    }

    @Test
    void nearingTheEndReadsTheNextPagesOnceAndAddsThemUnderTheCursor() {
        AppModel model = onManyReleases();
        Effect.LoadMoreReleases more = assertInstanceOf(Effect.LoadMoreReleases.class, model.update(Command.END));
        assertEquals(WorkClient.FIRST_PAGES, more.after());
        assertEquals(OptionalLong.of(FIRST + 1000), more.latest(), "the latest is known to mark it again");
        assertSame(Effect.NONE, model.update(Command.MOVE_UP), "nothing more is asked while they are read");
        String last = tab(model).selected().orElseThrow().tag();

        model.onMoreReleases(
                more.requestId(),
                more.listsId(),
                Optional.of(releases(0, 100)),
                paging(WorkClient.FIRST_PAGES + 1, true, false),
                Optional.empty());

        assertEquals(FIRST + 100, tab(model).allRows().size());
        assertEquals(last, tab(model).selected().orElseThrow().tag(), "the cursor stays on its release");
        assertEquals(WorkClient.FIRST_PAGES + 1, tab(model).paging().pages());
        assertTrue(screen(model).contains("Releases 400 of 12703"), screen(model));
    }

    @Test
    void releasesReadForAnEarlierReadOfTheTabAreDropped() {
        AppModel model = onManyReleases();
        Effect.LoadMoreReleases more = assertInstanceOf(Effect.LoadMoreReleases.class, model.update(Command.END));
        Effect.Batch refresh = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
        Effect.LoadReleases load = refresh.effects().stream()
                .filter(Effect.LoadReleases.class::isInstance)
                .map(Effect.LoadReleases.class::cast)
                .findFirst()
                .orElseThrow();

        model.onMoreReleases(
                more.requestId(),
                more.listsId(),
                Optional.of(releases(0, 100)),
                paging(WorkClient.FIRST_PAGES + 1, true, false),
                Optional.empty());

        assertEquals(FIRST, tab(model).allRows().size(), "a refresh replaced what they continue");
        assertTrue(tab(model).paging().growing().isEmpty(), "the wait is over");
        assertEquals(WorkClient.FIRST_PAGES, load.pages());
    }

    @Test
    void aRefreshReadsAsManyPagesAsTheTabHolds() {
        AppModel model = onManyReleases();
        Effect.LoadMoreReleases more = assertInstanceOf(Effect.LoadMoreReleases.class, model.update(Command.END));
        model.onMoreReleases(
                more.requestId(),
                more.listsId(),
                Optional.of(releases(0, 500)),
                paging(WorkClient.FIRST_PAGES + WorkClient.MORE_PAGES, true, false),
                Optional.empty());

        Effect.Batch refresh = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
        Effect.LoadReleases load = refresh.effects().stream()
                .filter(Effect.LoadReleases.class::isInstance)
                .map(Effect.LoadReleases.class::cast)
                .findFirst()
                .orElseThrow();

        assertEquals(WorkClient.FIRST_PAGES + WorkClient.MORE_PAGES, load.pages());
        assertEquals(800, tab(model).allRows().size(), "the releases stay while they are read again");
    }

    @Test
    void theListDoesNotGrowWhileARefreshReadsItAgain() {
        AppModel model = onManyReleases();
        model.update(Command.REFRESH);

        assertSame(Effect.NONE, model.update(Command.END), "the refresh's first report would drop older pages");
        assertEquals(FIRST, tab(model).allRows().size());
    }

    @Test
    void theListDoesNotGrowWhileItsFirstPagesArrive() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases load = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        model.onReleases(load.requestId(), releases(FIRST, 100), Optional.empty(), paging(1, true, true));

        assertSame(Effect.NONE, model.update(Command.END));
        assertTrue(tab(model).loading(), "more of the read is on its way");
        assertTrue(screen(model).contains("Reading older releases"), screen(model));
    }

    @Test
    void aFailedReadOfOlderReleasesKeepsTheListAndSaysWhy() {
        AppModel model = onManyReleases();
        Effect.LoadMoreReleases more = assertInstanceOf(Effect.LoadMoreReleases.class, model.update(Command.END));

        model.onMoreReleases(
                more.requestId(),
                more.listsId(),
                Optional.empty(),
                ReleasesTab.Paging.NONE,
                Optional.of("Server Error"));

        assertEquals(FIRST, tab(model).allRows().size());
        assertTrue(tab(model).paging().canGrow(), "the next move near the end asks again");
        assertEquals(
                "Cannot read older releases: Server Error",
                tab(model).notice().orElseThrow().text());
    }

    @Test
    void aListThatReachesGitHubsLastPageSaysSo() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases load = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        model.onReleases(load.requestId(), releases(FIRST, FIRST), Optional.empty(), paging(100, true, false));

        assertSame(Effect.NONE, model.update(Command.END));
        assertFalse(tab(model).paging().canGrow());
        assertTrue(screen(model).contains("GitHub lists no older releases here"), screen(model));
    }
}

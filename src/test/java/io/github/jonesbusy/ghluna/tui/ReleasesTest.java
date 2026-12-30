package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comparison;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The releases tab, a release's notes and files, and copying their links. */
class ReleasesTest {

    private static final Instant NOW = TestClock.NOW;
    private static final String BASE = "https://github.com/octocat/gh-luna/releases";

    static Release release(
            long id, String tag, String name, boolean draft, boolean prerelease, boolean latest, int daysAgo) {
        String notes = id == 3 ? """
                ## What's changed

                - Show the releases of a repository
                - Copy a download link with y

                **Full changelog**: https://github.com/octocat/gh-luna/compare/v1.1.0...v1.2.0
                """ : "";
        List<Release.Asset> assets = id == 3
                ? List.of(
                        new Release.Asset(
                                "gh-luna-linux-x86_64",
                                12_900_000,
                                1204,
                                BASE + "/download/v1.2.0/gh-luna-linux-x86_64",
                                false),
                        new Release.Asset(
                                "gh-luna-macos-aarch64",
                                12_400_000,
                                310,
                                BASE + "/download/v1.2.0/gh-luna-macos-aarch64",
                                false))
                : List.of();
        List<Release.Asset> sources = draft
                ? List.of()
                : List.of(
                        new Release.Asset(
                                "Source code (zip)",
                                0,
                                0,
                                "https://github.com/octocat/gh-luna/archive/refs/tags/" + tag + ".zip",
                                true),
                        new Release.Asset(
                                "Source code (tar.gz)",
                                0,
                                0,
                                "https://github.com/octocat/gh-luna/archive/refs/tags/" + tag + ".tar.gz",
                                true));
        return new Release(
                id,
                tag,
                name,
                notes,
                draft,
                prerelease,
                latest,
                "alice",
                NOW.minus(Duration.ofDays(daysAgo)),
                "main",
                BASE + "/tag/" + tag,
                assets,
                sources);
    }

    static List<Release> releases() {
        return List.of(
                release(4, "v1.3.0-rc.1", "", false, true, false, 1),
                release(3, "v1.2.0", "gh-luna 1.2.0", false, false, true, 3),
                release(5, "v1.3.0", "Next one", true, false, false, 0),
                release(2, "v1.1.0", "gh-luna 1.1.0", false, false, false, 40));
    }

    /** A clone open on the releases tab, its releases read. */
    static AppModel onReleases() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases load = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        model.onReleases(load.requestId(), releases());
        return model;
    }

    /** The release v1.2.0 open, with notes and files. */
    static AppModel onRelease() {
        AppModel model = onReleases();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        return model;
    }

    private static RepoPopup.ReleasePage page(AppModel model) {
        return assertInstanceOf(
                RepoPopup.ReleasePage.class, model.state().open().work().popup().orElseThrow());
    }

    private static ReleasesTab tab(AppModel model) {
        return model.state().open().work().releases();
    }

    @Test
    void compareAPrereleaseWithANewerMaintenanceReleaseOutsideTheFilter() throws IOException {
        AppModel model = onReleases();
        model.onReleases(
                tab(model).requestId(),
                List.of(
                        release(4, "v2.0-rc1", "", false, true, false, 5),
                        release(7, "v2.0-beta", "", false, true, false, 10),
                        release(8, "v1.4.9", "", false, false, true, 1)));
        model.update(Command.START_FILTER);
        "tag:rc1".chars().forEach(c -> model.update(new Action.Type(c)));
        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN));
        ReleasesTab before = tab(model);
        assertEquals(Effect.NONE, model.update(Command.VIEW_DIFF));
        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN));
        ScreensGoldenTest.assertGolden("release-base-60x16.txt", model, 60, 16);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
        assertEquals(before, tab(model));
        model.update(Command.VIEW_DIFF);
        model.update(Command.END);
        Effect.LoadCompare load = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));
        assertEquals("v1.4.9", load.base());
        assertEquals("v2.0-rc1", load.head());
        model.onComparison(
                load.requestId(), new Comparison(Comparison.Status.IDENTICAL, 0, 0, 0, "abc", List.of(), List.of()));
        assertTrue(frame(model).contains("identical"), frame(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
        assertEquals(before, tab(model));
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void aDeletedTagLeavesTheReleasesAvailable() {
        AppModel model = onReleases();
        ReleasesTab before = tab(model);
        model.update(Command.VIEW_DIFF);
        Effect.LoadCompare load = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));
        model.onComparisonFailure(load.requestId(), "Tag or branch missing or inaccessible");
        assertTrue(frame(model).contains("Tag or branch missing"), frame(model));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before, tab(model));
    }

    @Test
    void theReleasesAreReadTheFirstTimeTheTabIsShownOnly() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases load = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        assertTrue(tab(model).loading());

        model.onReleases(load.requestId(), releases());
        model.update(Command.TAB_OVERVIEW);

        assertEquals(Effect.NONE, model.update(Command.TAB_RELEASES), "the releases read before stay");
        assertEquals(4, tab(model).rows().size());
    }

    @Test
    void theNewestComeFirstAndAnOlderReadIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases stale = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        Effect.Batch refresh = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
        Effect.LoadReleases fresh = refresh.effects().stream()
                .filter(Effect.LoadReleases.class::isInstance)
                .map(Effect.LoadReleases.class::cast)
                .findFirst()
                .orElseThrow();

        model.onReleases(stale.requestId(), List.of(releases().getFirst()));
        assertTrue(tab(model).releases().isEmpty(), "the first read came late");

        model.onReleases(fresh.requestId(), releases());
        assertEquals(
                List.of("v1.3.0", "v1.3.0-rc.1", "v1.2.0", "v1.1.0"),
                tab(model).rows().stream().map(Release::tag).toList());
    }

    @Test
    void theFilterKnowsTheKindsOfRelease() {
        AppModel model = onReleases();
        model.update(Command.START_FILTER);
        "is:prerelease".chars().forEach(c -> model.update(new Action.Type(c)));
        assertEquals(
                List.of("v1.3.0-rc.1"),
                tab(model).rows().stream().map(Release::tag).toList());

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.START_FILTER);
        "is:release".chars().forEach(c -> model.update(new Action.Type(c)));
        assertEquals(
                List.of("v1.2.0", "v1.1.0"),
                tab(model).rows().stream().map(Release::tag).toList());

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.START_FILTER);
        "is:latest".chars().forEach(c -> model.update(new Action.Type(c)));
        assertEquals(
                List.of("v1.2.0"), tab(model).rows().stream().map(Release::tag).toList());
    }

    @Test
    void theOrderKeepsTheCursorOnItsRelease() {
        AppModel model = onReleases();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals("v1.2.0", tab(model).selected().orElseThrow().tag());

        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);

        assertEquals(ReleaseSort.DOWNLOADS, tab(model).sort());
        assertEquals("v1.2.0", tab(model).rows().getFirst().tag(), "the most downloaded first");
        assertEquals("v1.2.0", tab(model).selected().orElseThrow().tag());
    }

    @Test
    void capitalOCopiesTheLinkOfTheReleaseUnderTheCursor() {
        AppModel model = onReleases();
        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_LINK));
        assertEquals(BASE + "/tag/v1.3.0", copy.text());
        assertEquals("the link of v1.3.0", copy.what());

        model.onCopied(new AppState.OpenRepo.Note(true, "Copied " + copy.what()));
        assertEquals(
                "Copied the link of v1.3.0", tab(model).notice().orElseThrow().text());

        model.update(Command.MOVE_DOWN);
        assertTrue(tab(model).notice().isEmpty(), "the notice was about the release the cursor left");
    }

    @Test
    void capitalOCopiesTheLinkOWouldOpenOnTheOtherTabs() {
        AppModel model = onReleases();
        model.update(Command.TAB_PULLS);
        assertEquals(
                new Effect.Copy(
                        "https://github.com/octocat/gh-luna/pull/42", "https://github.com/octocat/gh-luna/pull/42"),
                model.update(Command.COPY_LINK));
    }

    @Test
    void enterOpensTheNotesAndCapitalOCopiesTheFirstFileAtOnce() {
        AppModel model = onRelease();
        RepoPopup.ReleasePage page = page(model);
        assertEquals("v1.2.0", page.release().tag());
        assertFalse(page.onFiles(), "a release with notes opens on its notes");

        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_LINK));
        assertEquals(BASE + "/download/v1.2.0/gh-luna-linux-x86_64", copy.text());
    }

    @Test
    void tabMovesTheArrowsToTheFilesAndCapitalOCopiesTheChosenOne() {
        AppModel model = onRelease();
        model.update(Command.NEXT_TAB);
        assertTrue(page(model).onFiles());

        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_LINK));
        assertEquals("https://github.com/octocat/gh-luna/archive/refs/tags/v1.2.0.zip", copy.text());

        model.onCopied(AppState.OpenRepo.Note.info("Sent " + copy.what() + " to the terminal's clipboard"));
        assertEquals(
                "Sent the link of Source code (zip) to the terminal's clipboard",
                page(model).note().orElseThrow().text());
        assertTrue(tab(model).notice().isEmpty(), "the note goes on the release on screen");

        model.update(Command.END);
        assertEquals(
                "Source code (tar.gz)", page(model).selected().orElseThrow().name());
        assertTrue(page(model).note().isEmpty());
    }

    @Test
    void theArrowsScrollTheNotesWithinTheirLength() {
        AppModel model = onRelease();
        model.update(Command.MOVE_DOWN, 10, 80, 16);
        assertEquals(1, page(model).scroll());
        assertEquals(0, page(model).cursor(), "the files stay where they were");

        model.update(Command.END, 10, 80, 16);
        int last = page(model).scroll();
        model.update(Command.MOVE_DOWN, 10, 80, 16);
        assertEquals(last, page(model).scroll(), "the notes stop at their end");
        model.update(Command.HOME, 10, 80, 16);
        assertEquals(0, page(model).scroll());
    }

    @Test
    void aReleaseWithoutNotesOpensOnItsFiles() {
        AppModel model = onReleases();
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(page(model).onFiles());
    }

    @Test
    void aDraftHasNoSourceArchives() {
        AppModel model = onReleases();
        model.update(Command.OPEN);
        RepoPopup.ReleasePage page = page(model);
        assertTrue(page.release().draft());
        assertTrue(page.release().downloads().isEmpty());
        assertEquals(
                new Effect.Copy(BASE + "/tag/v1.3.0", "the link of v1.3.0"),
                model.update(Command.COPY_LINK),
                "no file to copy: the release's own link");
        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));
    }

    @Test
    void oOpensTheReleasePageAndEscClosesThePopup() {
        AppModel model = onRelease();
        model.update(Command.NEXT_TAB);
        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals(BASE + "/tag/v1.2.0", open.url(), "o opens the page, never starts a download");

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
        assertEquals(Section.RELEASES, model.state().open().work().section());
    }

    @Test
    void aRefreshReadsTheReleasesAgainOnceShown() {
        AppModel model = onReleases();
        Effect.Batch batch = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
        assertTrue(batch.effects().stream().anyMatch(Effect.LoadReleases.class::isInstance));
        assertEquals(4, tab(model).rows().size(), "the releases stay on screen meanwhile");
    }

    @Test
    void withoutATokenTheTabSaysHowToSignIn() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases load = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        model.onReleasesSignIn(load.requestId());
        assertTrue(tab(model).signIn());
        String frame = Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", Clock.fixed(NOW, ZoneOffset.UTC)).render(model.state(), 80, 24),
                80,
                24));
        assertTrue(frame.contains("Sign in to see the releases"), frame);
    }

    @Test
    void sizesReadAsPeopleSayThem() {
        assertEquals("900 B", AppView.size(900));
        assertEquals("1.5 KB", AppView.size(1536));
        assertEquals("12 MB", AppView.size(12_900_000));
        assertEquals("1,204", AppView.thousands(1204));
    }

    @Test
    void releases80x24() throws IOException {
        AppModel model = onReleases();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("releases-80x24.txt", model, 80, 24);
    }

    @Test
    void release80x24() throws IOException {
        ScreensGoldenTest.assertGolden("release-80x24.txt", onRelease(), 80, 24);
    }

    @Test
    void releaseFiles80x24() throws IOException {
        AppModel model = onRelease();
        model.update(Command.NEXT_TAB);
        model.update(Command.MOVE_DOWN);
        model.onCopied(new AppState.OpenRepo.Note(true, "Copied the link of gh-luna-macos-aarch64"));
        ScreensGoldenTest.assertGolden("release-files-80x24.txt", model, 80, 24);
    }

    @Test
    void release60x16() throws IOException {
        ScreensGoldenTest.assertGolden("release-60x16.txt", onRelease(), 60, 16);
    }
}
